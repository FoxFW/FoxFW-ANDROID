package com.foxfw.companion

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.view.View
import android.widget.RemoteViews

/**
 * FoxFW capture notifications (#250 / #251 / #293).
 *
 * MAIN status card (id [SUMMARY_ID]): persistent, ongoing (non-swipeable), gated by the "Notify on
 * new captures" pref. Shown while the app is open OR the background listener runs; removed when the
 * app is properly closed (back-to-exit / swiped away) and not listening. Title "FoxFW for Android";
 * second line "<STATE> · via Flipper BLE" where STATE is TRANSMITTING / RECEIVING / RADIO IDLE. A red
 * Stop button shows only while RECEIVING. Tapping the card opens Decode; tapping Stop stops the
 * listener and opens Decode. It lives on its own "Status" channel (DEFAULT) and is deliberately NOT in
 * the captures group and NOT a group summary — a group summary gets replaced by the latest child on
 * One UI, which hid the Stop button. DEFAULT (vs HIGH) means re-posting it after a swipe does NOT pop
 * up a heads-up, and DEFAULT still sorts it ABOVE the LOW capture list.
 *
 * CAPTURE notifications (ids [CHILD_BASE]..): one per capture (ring of [MAX_CHILDREN]); swipeable,
 * auto-cancel on tap; tapping opens that capture in the send screen. They live on a separate
 * "Captures" channel (MIN) and share [GROUP_CAPTURES] with their own group summary
 * ([CAPTURES_SUMMARY_ID]) so One UI bundles them under one header BELOW the status card — the lower
 * channel importance is what makes them sink beneath the card instead of floating above it.
 *
 * One UI history (Dec 2026): a RAW custom-content notification (setContent, no
 * DecoratedCustomViewStyle) made One UI drop the real notification for its generic placeholder. The
 * fix is DecoratedCustomViewStyle (system-decorated custom view) — verified working on One UI
 * 2026-12-09 WITH the custom small icon (ic_stat_fox), the red Stop button, and grouped captures.
 * USE_CUSTOM_STOP flips back to a plain system style for a one-line revert if a future One UI build
 * regresses.
 */
object CaptureAlerts {
    private const val PREFS = "foxfw_prefs"
    private const val KEY = "capture_notify"
    private const val CHANNEL_ID = "foxfw_captures"                // the status card ("Status", DEFAULT -> no heads-up pop-up on re-post)
    private const val CAPTURES_CHANNEL_ID = "foxfw_capture_list_min"   // the per-capture list ("Captures", MIN -> no status-bar icon, sits below the card)
    private const val CAPTURES_CHANNEL_ID_OLD = "foxfw_capture_list"   // retired LOW channel; deleted in ensureChannel so it stops showing a status-bar icon and does not linger in settings
    private const val UPDATES_CHANNEL_ID = "foxfw_capture_alerts"  // firmware updates ("Updates", HIGH -> heads-up)
    private const val GROUP_CAPTURES = "foxfw_captures_grp"        // captures bundle under their own summary, separate from the card
    private const val FW_UPDATE_ID = 2300
    private const val USE_CUSTOM_STOP = true
    private const val CHILD_BASE = 2200
    private const val MAX_CHILDREN = 8
    private const val CAPTURES_SUMMARY_ID = 2099
    const val SUMMARY_ID = 2100

    @Volatile private var appOpen = false
    @Volatile private var transmitting = false

    @Volatile var count = 0
        private set

    // One UI only re-sorts the card above the just-posted captures on a system trigger (a tab change,
    // a fresh startForegroundService), NOT on an in-burst notify. So after a capture burst settles we
    // fire one DELAYED re-post through that path. Debounced: each capture pushes the timer out, so it
    // runs once ~600ms after the LAST capture — mimicking the tab-change timing that already works.
    private val reRankHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var reRankRunnable: Runnable? = null
    private fun scheduleReRank(ctx: Context) {
        val app = ctx.applicationContext
        reRankRunnable?.let { reRankHandler.removeCallbacks(it) }
        val r = Runnable { if (visible() && !CaptureListener.active) postSummary(app) }
        reRankRunnable = r
        reRankHandler.postDelayed(r, 600)
    }

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    /** Settings master toggle ("Notify on new captures"). */
    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        if (on) {
            ensureChannel(ctx)
            if (appOpen && !CaptureListener.active) CaptureListenerService.anchor(ctx)
            else if (visible()) postSummary(ctx)
        } else {
            CaptureListenerService.close(ctx)   // stops the service + clears the card
        }
    }

    /** App launched / brought to the foreground → show the persistent status card. */
    fun appOpened(ctx: Context) {
        appOpen = true
        if (isEnabled(ctx)) { ensureChannel(ctx); CaptureListenerService.anchor(ctx) }
    }

    /** App properly closed (back-to-exit or swiped away, not just minimised). */
    fun appClosed(ctx: Context) {
        appOpen = false
        if (!CaptureListener.active) CaptureListenerService.close(ctx)   // keep it only while a background listen runs
    }

    /** Just mark the app closed (used by the service's own onTaskRemoved, which tears itself down). */
    fun markClosed() { appOpen = false }

    /** Is the app currently open? (the service decides whether to stay foreground on a listen-stop). */
    fun appIsOpen(): Boolean = appOpen

    /** Re-post the status card's current content (service calls this to refresh the foreground card). */
    fun refresh(ctx: Context) { if (visible()) postSummary(ctx) }

    /** Active TX flips the status line to TRANSMITTING for its duration. */
    fun setTransmitting(ctx: Context, on: Boolean) {
        transmitting = on
        if (visible()) postSummary(ctx)
    }

    private fun visible(): Boolean = appOpen || CaptureListener.active

    private fun stateLabel(): String = when {
        transmitting -> "TRANSMITTING"
        CaptureListener.active -> "RECEIVING"
        else -> "RADIO IDLE"
    }

    private fun connLabel(): String = when (FlipperTransport.kind) {
        LinkKind.USB -> "via Flipper USB"
        LinkKind.BLE -> "via Flipper BLE"
        else -> "Not Connected"
    }

    /** Record a capture → one swipeable per-capture notification + refresh the status card. */
    fun onCapture(ctx: Context, title: String, body: String, subTs: Long = 0L) {
        if (!isEnabled(ctx)) return
        ensureChannel(ctx)
        count++
        postChild(ctx, title, body, subTs)
        if (visible()) { postSummary(ctx); scheduleReRank(ctx) }   // immediate (content) + delayed (re-rank after the burst)
    }

    private fun navIntent(ctx: Context, reqCode: Int, subTs: Long?, action: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra("fox_nav", "decode")
        if (subTs != null) i.putExtra("fox_sub_ts", subTs)
        if (action != null) i.putExtra("fox_action", action)
        return PendingIntent.getActivity(
            ctx, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** The persistent status card. Also the listener service's foreground notification (SUMMARY_ID). */
    fun summaryNotification(ctx: Context): android.app.Notification {
        ensureChannel(ctx)
        val receiving = CaptureListener.active
        val title = "FoxFW for Android"
        val text = "${stateLabel()} · ${connLabel()}"
        val b = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fox)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(CaptureListener.active)   // ongoing ONLY while receiving; idle = dismissible so One UI sorts it ABOVE the captures
            .setOnlyAlertOnce(true)       // a status card; captures do the buzzing, not the card refresh
            .setWhen(System.currentTimeMillis())  // freshest FoxFW notification -> ranks on top of the captures
            .setShowWhen(false)
            .setContentIntent(navIntent(ctx, SUMMARY_ID, null, null))

        if (USE_CUSTOM_STOP) {
            fun buildView(layout: Int): RemoteViews {
                val rv = RemoteViews(ctx.packageName, layout)
                rv.setTextViewText(R.id.notif_title, title)
                rv.setTextViewText(R.id.notif_text, text)
                runCatching { rv.setViewVisibility(R.id.notif_recent, View.GONE) }
                rv.setViewVisibility(R.id.notif_stop, if (receiving) View.VISIBLE else View.GONE)
                rv.setOnClickPendingIntent(R.id.notif_stop, stopIntent(ctx))
                return rv
            }
            b.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(buildView(R.layout.notif_capture_small))
                .setCustomBigContentView(buildView(R.layout.notif_capture_big))
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
            if (receiving) b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent(ctx))
        }
        return b.build()
    }

    private fun postSummary(ctx: Context) {
        val svc = CaptureListenerService.running
        when {
            // Receiving: keep the FGS card attached (ongoing) so a backgrounded listen survives.
            svc != null && CaptureListener.active -> svc.updateCard()
            // Idle: re-post THROUGH the service start path (startForegroundService -> onStartCommand),
            // not a direct method call. One UI only re-ranks the card above the just-posted captures on
            // that path (a direct notify/updateCard mid-capture-burst doesn't re-sort) — this is exactly
            // what a tab change does, which is the only thing that re-ordered them before.
            svc != null -> CaptureListenerService.anchor(ctx)
            else -> runCatching { NotificationManagerCompat.from(ctx).notify(SUMMARY_ID, summaryNotification(ctx)) }
        }
    }

    /** Remove the status card (keeps the running tally). */
    fun clear(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(SUMMARY_ID) }
        cancelChildren(ctx)
    }

    /** Remove the status card + every capture, and reset the tally. */
    fun clearAll(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(SUMMARY_ID) }
        cancelChildren(ctx)
        count = 0
    }

    private fun captureIntent(ctx: Context, subTs: Long, reqCode: Int): PendingIntent =
        navIntent(ctx, reqCode, subTs, null)   // auto-cancel removes the child; opens that .sub in the send screen

    /** One swipeable per-capture notification (ring of ids); tapping loads that .sub + auto-cancels. */
    private fun postChild(ctx: Context, title: String, body: String, subTs: Long) {
        val id = CHILD_BASE + ((count - 1).coerceAtLeast(0) % MAX_CHILDREN)
        val n = NotificationCompat.Builder(ctx, CAPTURES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fox)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_CAPTURES)
            .setContentIntent(captureIntent(ctx, subTs, id))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
        postCapturesSummary(ctx)
    }

    /** The captures' own group summary (separate from the status card) so One UI bundles every capture
     *  under one header, below the status card. Swipe it to clear the whole capture bundle. */
    private fun postCapturesSummary(ctx: Context) {
        val n = NotificationCompat.Builder(ctx, CAPTURES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fox)
            .setContentTitle("Captures")
            .setContentText(if (count == 1) "1 capture" else "$count captures")
            .setGroup(GROUP_CAPTURES)
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(navIntent(ctx, CAPTURES_SUMMARY_ID, null, null))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(CAPTURES_SUMMARY_ID, n) }
    }

    private fun cancelChildren(ctx: Context) {
        val m = NotificationManagerCompat.from(ctx)
        for (i in 0 until MAX_CHILDREN) runCatching { m.cancel(CHILD_BASE + i) }
        runCatching { m.cancel(CAPTURES_SUMMARY_ID) }
    }

    /** Stop button → stop the continuous listener and open Decode (handled in MainActivity). */
    private fun stopIntent(ctx: Context): PendingIntent = navIntent(ctx, 2101, null, "stop")

    /** A Flipper firmware update is available — notify on the "Updates" channel; tap opens the update
     *  page. Independent of the capture pref (different feature); the user mutes it via its channel. */
    fun notifyFirmwareUpdate(ctx: Context, latestTag: String) {
        ensureChannel(ctx)
        val title = "Flipper firmware update available"
        val text = if (latestTag.isNotBlank()) "$latestTag is ready — tap to update" else "A new FoxFW build is ready — tap to update"
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra("fox_nav", "fwupdate")
        val pi = PendingIntent.getActivity(
            ctx, FW_UPDATE_ID, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(ctx, UPDATES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fox)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pi)
        if (USE_CUSTOM_STOP) {
            // Reuse the capture layouts, recolour the button green and relabel it "Update".
            fun buildView(layout: Int): RemoteViews {
                val rv = RemoteViews(ctx.packageName, layout)
                rv.setTextViewText(R.id.notif_title, title)
                rv.setTextViewText(R.id.notif_text, text)
                runCatching { rv.setViewVisibility(R.id.notif_recent, View.GONE) }
                rv.setTextViewText(R.id.notif_stop, "Update")
                rv.setInt(R.id.notif_stop, "setBackgroundResource", R.drawable.notif_update_bg)
                rv.setViewVisibility(R.id.notif_stop, View.VISIBLE)
                rv.setOnClickPendingIntent(R.id.notif_stop, pi)
                return rv
            }
            b.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(buildView(R.layout.notif_capture_small))
                .setCustomBigContentView(buildView(R.layout.notif_capture_big))
        }
        runCatching { NotificationManagerCompat.from(ctx).notify(FW_UPDATE_ID, b.build()) }
    }

    fun clearFirmwareUpdate(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(FW_UPDATE_ID) }
    }

    private fun ensureChannel(ctx: Context) {
        val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // "Status" = the persistent status card (id foxfw_captures). DEFAULT, not HIGH: re-posting the
        // card after a swipe then reappears quietly (no heads-up pop-up), and DEFAULT still sorts it
        // ABOVE the LOW capture list. Importance is locked once a channel exists, so the card uses the
        // id that was already DEFAULT and firmware-updates take the id that was already HIGH — a pure
        // rename each way, nothing deleted, so no "category deleted" ghost.
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Status", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "FoxFW connection + radio status card"
            },
        )
        // "Captures" = the per-capture list. MIN on purpose: an IMPORTANCE_MIN channel shows NO status-bar
        // icon (so only the status card's fox shows up top) and drops into One UI's quiet section, so the
        // captures bundle BELOW the status card. The retired LOW id is deleted here: channel importance is
        // locked once created, so reaching MIN needs a fresh id, and removing the old one keeps a single
        // "Captures" entry in settings with no leftover ghost.
        mgr.deleteNotificationChannel(CAPTURES_CHANNEL_ID_OLD)
        mgr.createNotificationChannel(
            NotificationChannel(CAPTURES_CHANNEL_ID, "Captures", NotificationManager.IMPORTANCE_MIN).apply {
                description = "New sub-GHz / WiFi captures"
                enableVibration(false)
            },
        )
        // "Updates" = Flipper firmware-update available (id foxfw_capture_alerts, already HIGH). HIGH so
        // it heads-up — a firmware update is worth noticing.
        mgr.createNotificationChannel(
            NotificationChannel(UPDATES_CHANNEL_ID, "Updates", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Flipper firmware update available"
            },
        )
    }
}
