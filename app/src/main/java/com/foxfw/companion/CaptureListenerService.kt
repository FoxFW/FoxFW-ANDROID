package com.foxfw.companion

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** UI-observable state for the background capture listener (task #250 step 2). */
object CaptureListener {
    var active by mutableStateOf(false)

    // TX vs live-RX hand-off: a TX can't launch the helper FAP while the RXCONT FAP is resident
    // (the loader is held -> appStart false-succeeds -> NotTransmitted). FlipperRf.tx() raises [txHold];
    // the RX loop below stops its stream, sets [rxIdle], and idles WITHOUT relaunching until txHold
    // clears, then resumes RXCONT. @Volatile: written from the TX coroutine, read from the RX loop.
    @Volatile var txHold = false
    @Volatile var rxIdle = false

    // When the RXCONT/CLISTREAM stream was last told to stop (ms since epoch). FlipperRf.freeLoader()
    // waits out the resident fox_cli_stream FAP's fixed drain + loader unload from this point before a
    // TX appStart, so a transmit soon after (or during) a listen doesn't false-succeed into a still-held
    // loader ("didn't transmit"). @Volatile: written on the stop coroutine, read on the TX coroutine.
    @Volatile var streamStopAt = 0L
}

/** One-shot nav signals set by a tapped capture notification; consumed by MainActivity + DecodeScreen. */
object CaptureNav {
    var openDecode by mutableStateOf(0)   // bump to request the Decode tab
    var loadSubTs by mutableStateOf(0L)   // a capture's DecodeFeed tMs to load into Decode (0 = none)
}

/**
 * Continuous background sub-GHz capture listener. Re-arms the Flipper RX in a loop inside a
 * foreground service, so captures keep decoding — and notifying via CaptureAlerts — while the app
 * is backgrounded or the screen is off. Uses the Decode screen's current settings (DecodeState).
 * The foreground notification IS the CONNECTED/RECEIVING status summary ("N so far · via Flipper BLE") (shares the id
 * CaptureAlerts.SUMMARY_ID, which CaptureAlerts updates on every capture). Modelled on CrackService.
 */
class CaptureListenerService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile private var loop: Job? = null
    @Volatile private var foreground = false
    private val cli = FlipperCli()

    override fun onCreate() { super.onCreate(); running = this }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = when (intent?.action) {
        ACTION_CLOSE  -> { closeService(); START_NOT_STICKY }
        ACTION_STOP   -> { stopLoop(); START_STICKY }
        ACTION_LISTEN -> { ensureForeground(); startLoop(); START_STICKY }   // listening survives backgrounding
        // ANCHOR / app-open: card only, no RX loop. NOT sticky on purpose — a START_STICKY anchor gets the
        // service recreated with a null intent after the task is swiped away, which re-posts the card, so
        // the notifications never clear on full close. Non-sticky => swipe-away -> onTaskRemoved clears and
        // nothing re-creates it.
        else          -> { ensureForeground(); START_NOT_STICKY }
    }

    private fun ensureForeground() { postCard() }

    fun updateCard() { postCard() }

    /** Post/refresh the status card. Always enters foreground first (satisfies the startForegroundService
     *  5s obligation + posts the card), then — while NOT receiving — DETACHES so the card becomes a plain
     *  DISMISSIBLE notification. One UI sinks ongoing (foreground-service) notifications below dismissible
     *  ones, so a detached DEFAULT card sorts ABOVE the LOW captures. While receiving it stays attached
     *  (ongoing) so a backgrounded listen survives. */
    private fun postCard() {
        runCatching { startForegroundCompat(CaptureAlerts.summaryNotification(this)) }
        foreground = true
        if (!CaptureListener.active) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
            runCatching {
                androidx.core.app.NotificationManagerCompat.from(this)
                    .notify(CaptureAlerts.SUMMARY_ID, CaptureAlerts.summaryNotification(this))
            }
        }
    }

    /** Begin the continuous RX loop (RECEIVING). */
    private fun startLoop() {
        if (loop != null) return
        CaptureListener.active = true
        CompanionLink.radioBusy = true   // we own the Flipper loader for the whole listen
        CaptureAlerts.setEnabled(this, true)   // listening implies notifications on
        ensureForeground()                      // refresh the card to RECEIVING + Stop
        loop = scope.launch {
            var started = false
            var backStop = false
            var lastCnt = 0L
            var lastHb = 0L
            val block = Regex("<FOXRX cnt=(\\d+)[^>]*>\\r?\\n([\\s\\S]*?)</FOXRX>")
            while (isActive && CaptureListener.active) {
                if (CaptureListener.txHold) {                 // a TX wants the radio: stop the stream + idle
                    if (started) { runCatching { cli.streamStop() }; started = false; delay(300) }
                    CaptureListener.rxIdle = true
                    delay(150)
                    continue                                   // do NOT relaunch while a TX holds the loader
                }
                CaptureListener.rxIdle = false
                if (!FlipperRf.connected) { started = false; delay(1500); continue }
                if (!started) {
                    val p = DecodeState.captureParams()   // [freqHz, dev, ms, preset]
                    lastCnt = 0L
                    runCatching { FlipperRf.writeCustomPreset(DecodeState.currentCustom()) }   // custom modulation preset (#258)
                    started = runCatching { cli.streamStart("RXCONT ${p[0]} ${p[1]} ${p[3]} ${rssiDbm(this@CaptureListenerService)}") }.getOrDefault(false)
                    if (!started) { delay(1500); continue }
                }
                val now = System.currentTimeMillis()
                if (now - lastHb >= 2000) { runCatching { cli.streamHeartbeat() }; lastHb = now }
                val out = runCatching { cli.streamReadOut() }.getOrNull()
                if (out != null) {
                    for (m in block.findAll(out)) {
                        val cnt = m.groupValues[1].toLongOrNull() ?: continue
                        if (cnt <= lastCnt) continue
                        lastCnt = cnt
                        val body = m.groupValues[2]
                        if (body.isNotBlank()) {
                            val frames = if (FobEngine.available) runCatching { FobEngine.decode(body).first }.getOrNull().orEmpty() else emptyList()
                            if (frames.isNotEmpty()) DecodeFeed.add(frames, body)   // rich automotive/gate decode -> CaptureAlerts.onCapture
                            else DecodeFeed.addRaw(body)                            // generic capture the Flipper decoded (Princeton etc.)
                        }
                    }
                    if (out.contains("reason=back")) { backStop = true; break }   // Flipper Back -> stop everything
                    else if (out.contains("<FOXSTREAMEND>")) started = false        // unexpected end -> relaunch
                }
                delay(700)   // poll the growing out.txt
            }
            if (backStop) stopLoop()   // Flipper user pressed Back -> stop the whole listen
        }
    }

    /** Stop the RX loop but keep the anchor card (RADIO IDLE) while the app is open; else fully stop. */
    private fun stopLoop() {
        CaptureListener.active = false
        CompanionLink.radioBusy = false
        loop?.cancel(); loop = null
        scope.launch { runCatching { cli.streamStop() } }   // let the Flipper end rx_foxden
        if (CaptureAlerts.appIsOpen()) ensureForeground()    // stay foreground; card -> RADIO IDLE (Stop hidden)
        else closeService()
    }

    /** Tear down: drop the card and the service. */
    private fun closeService() {
        CaptureListener.active = false
        CompanionLink.radioBusy = false
        loop?.cancel(); loop = null
        foreground = false
        stopForegroundCompat()
        CaptureAlerts.clearAll(this)
        scope.launch { runCatching { cli.streamStop() }; stopSelf() }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App swiped from recents: stop the Flipper stream + clear the notification. A hard force-stop
        // gives no callback, so the firmware heartbeat/watchdog is the backstop there (~12s).
        CaptureAlerts.markClosed()   // swiped away -> app is closed; this service tears itself down
        closeService()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = null
        CaptureListener.active = false
        CompanionLink.radioBusy = false
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startForeground(CaptureAlerts.SUMMARY_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(CaptureAlerts.SUMMARY_ID, n)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
    }

    companion object {
        @Volatile var running: CaptureListenerService? = null
        const val ACTION_STOP = "com.foxfw.companion.STOP_LISTEN"
        const val ACTION_LISTEN = "com.foxfw.companion.LISTEN"
        const val ACTION_ANCHOR = "com.foxfw.companion.ANCHOR"
        const val ACTION_CLOSE = "com.foxfw.companion.CLOSE"

        // Continuous-read RSSI squelch (dBm), user-tunable in Settings -> Captures. The firmware only
        // records while the signal beats this, so a higher (less negative) value = closer-fob-only, a
        // lower value = longer range. Sent to the firmware as the 4th RXCONT arg; read fresh each time
        // listening (re)starts, so a change in Settings applies on the next start. Watch for noise
        // much below ~-78.
        private const val PREFS = "foxfw_prefs"
        private const val RSSI_KEY = "rxcont_rssi"
        const val RSSI_DEFAULT = -72
        const val RSSI_MIN = -85
        const val RSSI_MAX = -55
        fun rssiDbm(ctx: Context): Int =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(RSSI_KEY, RSSI_DEFAULT)
        fun setRssiDbm(ctx: Context, v: Int) =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(RSSI_KEY, v.coerceIn(RSSI_MIN, RSSI_MAX)).apply()

        private fun fgs(ctx: Context, action: String) {
            val i = Intent(ctx, CaptureListenerService::class.java).setAction(action)
            runCatching { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i) }
        }

        /** App open: hold the non-swipeable status card (no RX loop). */
        fun anchor(ctx: Context) = fgs(ctx, ACTION_ANCHOR)

        /** Start the continuous RX loop. */
        fun start(ctx: Context) = fgs(ctx, ACTION_LISTEN)

        /** Stop the RX loop (card stays as RADIO IDLE while the app is open). */
        fun stop(ctx: Context) {
            runCatching { ctx.startService(Intent(ctx, CaptureListenerService::class.java).setAction(ACTION_STOP)) }
        }

        /** App closed: tear the service + card down. */
        fun close(ctx: Context) {
            runCatching { ctx.startService(Intent(ctx, CaptureListenerService::class.java).setAction(ACTION_CLOSE)) }
        }
    }
}
