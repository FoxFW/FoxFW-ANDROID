package com.foxfw.companion

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.foxfw.companion.ui.Fox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * FoxFW-only gate. This companion is built exclusively for FoxFW v2.1+ (the first version carrying
 * the companion IO app + the core firmware work the app relies on), so on connect it verifies:
 *   1. the Flipper runs FoxFW v2.1 or newer  (device_info key `fox_version`, added by FoxFW)
 *   2. the companion IO app is installed      (the fox_android_companion.fap on SD)
 * No FoxFW, or too old -> a blocking dialog pointing at the FoxFW download. The companion IO app now
 * ships with FoxFW v2.1+, so if it's absent it was removed: on FoxFW 2.1.2+ the APK's bundled copy is
 * installed automatically, and only if that fails (or on older FoxFW) is a dismissable "reinstall" notice shown.
 */
/** Nav bridge: the companion-missing gate (rendered outside FoxApp) asks FoxApp to open Firmware
 *  Update, mirroring the SpecHandoff pattern. */
object GateNav {
    var openFwUpdate by mutableStateOf(false)
}

object FoxGate {
    const val IO_FAP = "/ext/apps/System/fox_android_companion.fap"
    const val FOXFW_URL = "https://github.com/FoxFW"
    /** Written by Fox Companion (v2+) on every launch and by the apps after they install it. No file = v1. */
    const val COMPANION_VERSION_FILE = "/ext/apps_data/fox_companion/version.txt"
    /** Version of the copy in this APK's assets — keep in step with FOX_COMPANION_VERSION in the FAP. */
    const val BUNDLED_COMPANION_VERSION = 4
    /** Lowest companion this app works with. Kept equal to FoxDen's (one number to remember). */
    const val REQUIRED_COMPANION_VERSION = 4
    private const val MIN_MAJOR = 2
    private const val MIN_MINOR = 1

    data class Result(val isFoxFw: Boolean, val versionOk: Boolean, val version: String?, val ioInstalled: Boolean,
                      val needsUpdate: Boolean = false)

    /** Install the bundled companion and record its version. Returns deployFap's status string. */
    suspend fun installBundled(bytes: ByteArray, onProgress: ((Float) -> Unit)?): String {
        val res = FlipperRf.deployFap(bytes, onProgress)
        if (res.endsWith("OK")) {
            val l = FlipperTransport.active
            if (l != null) {
                l.storageMkdir("/ext/apps_data")
                l.storageMkdir(COMPANION_VERSION_FILE.substringBeforeLast('/'))
                l.storageWrite(COMPANION_VERSION_FILE, "$BUNDLED_COMPANION_VERSION\n".toByteArray())
            }
        }
        return res
    }

    /** True when a FoxFW version string is >= 2.1 (handles "2.1", "2.1.3", "2.10", "v2.2", …). */
    fun versionAtLeast(v: String?): Boolean {
        if (v == null) return false
        val nums = Regex("""\d+""").findAll(v).map { it.value.toInt() }.toList()
        if (nums.isEmpty()) return false
        val major = nums[0]
        val minor = nums.getOrElse(1) { 0 }
        return major > MIN_MAJOR || (major == MIN_MAJOR && minor >= MIN_MINOR)
    }

    /** True when the bundled companion FAP is safe to install on this FoxFW (built against the 2.1.2 SDK). */
    fun canAutoInstall(v: String?): Boolean = atLeast(v, 2)

    /** FoxFW 2.1.3+ ships a v2 companion itself (its version file appears the first time it runs). */
    fun firmwareShipsV2(v: String?): Boolean = atLeast(v, 3)

    private fun atLeast(v: String?, wantPatch: Int): Boolean {
        if (v == null) return false
        val nums = Regex("""\d+""").findAll(v).map { it.value.toInt() }.toList()
        if (nums.isEmpty()) return false
        val major = nums[0]
        val minor = nums.getOrElse(1) { 0 }
        val patch = nums.getOrElse(2) { 0 }
        if (major != 2) return major > 2
        if (minor != 1) return minor > 1
        return patch >= wantPatch
    }

    private fun String.normKey() = lowercase().filter { it.isLetterOrDigit() }

    suspend fun check(fle: FlipperBle): Result? {
        // If device_info can't be read (flaky RPC right after connect), DON'T gate — returning a
        // "not FoxFW" result here falsely blocked a real FoxFW Flipper. null => show nothing.
        val info = (FlipperTransport.active ?: fle).deviceInfo() ?: return null
        val foxVer = info.firstOrNull { it.first.normKey() == "foxversion" }?.second
        val link = FlipperTransport.active ?: fle
        val io = runCatching { link.storageStat(IO_FAP) }.getOrDefault(false)
        val installedVer = if (!io) 0 else runCatching {
            link.storageRead(COMPANION_VERSION_FILE)?.let { String(it).trim().toIntOrNull() }
        }.getOrNull() ?: if (firmwareShipsV2(foxVer)) BUNDLED_COMPANION_VERSION else 1
        val needsUpdate = io && installedVer < REQUIRED_COMPANION_VERSION && BUNDLED_COMPANION_VERSION >= REQUIRED_COMPANION_VERSION
        return Result(isFoxFw = foxVer != null, versionOk = versionAtLeast(foxVer), version = foxVer, ioInstalled = io,
            needsUpdate = needsUpdate)
    }
}

/**
 * Runs the FoxGate check whenever a Flipper connects and shows the appropriate dialog. Drop this once
 * into the app's root Box; it renders nothing until a check fails.
 */
@Composable
fun FoxGateDialogs(fle: FlipperBle) {
    val ctx = LocalContext.current
    var result by remember { mutableStateOf<FoxGate.Result?>(null) }
    var ioDismissed by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf<Float?>(null) }

    val linked = fle.conn == Conn.CONNECTED || UsbLink.usbConnected
    LaunchedEffect(linked, CompanionCache.reinstallTick) {
        result = if (linked) {
            ioDismissed = false
            try {
                val r = runCatching { FoxGate.check(fle) }.getOrNull()
                if (r != null && r.isFoxFw && r.versionOk && (!r.ioInstalled || r.needsUpdate) && FoxGate.canAutoInstall(r.version)) {
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching { ctx.assets.open(FoxGate.IO_FAP.substringAfterLast('/')).readBytes() }.getOrNull()
                    }
                    installProgress = 0f
                    val res = if (bytes != null) withContext(Dispatchers.IO) {
                        FoxGate.installBundled(bytes) { installProgress = it }
                    } else ""
                    if (res.endsWith("OK")) {
                        CompanionCache.companionJustInstalled = true
                        kotlinx.coroutines.delay(500)
                        CompanionLink.report(true)
                        r.copy(ioInstalled = true, needsUpdate = false)
                    } else r
                } else r
            } finally {
                installProgress = null
                if (fle.conn == Conn.CONNECTED || UsbLink.usbConnected) CompanionCache.gateDone = true
            }
        } else null
    }

    fun openFoxFw() = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FoxGate.FOXFW_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    installProgress?.let { p ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Installing companion app", color = Fox.amber) },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Copying Fox Companion to your Flipper… ${(p * 100).toInt()}%",
                        color = Fox.fg, fontSize = 13.sp, lineHeight = 18.sp)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { p },
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth().height(4.dp),
                        color = Fox.amber, trackColor = Fox.line,
                        gapSize = 0.dp, drawStopIndicator = {},
                    )
                    Text("About 30 seconds over Bluetooth, a few seconds over USB.",
                        color = Fox.muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
            },
            confirmButton = { },
            containerColor = Fox.surface,
        )
        return
    }

    val r = result ?: return

    if (!r.isFoxFw || !r.versionOk) {
        // Back = escape hatch: close this dialog and drop the link (BLE disconnects; USB has no software
        // disconnect — the cable owns it — so we close the app instead).
        BackHandler(enabled = true) {
            result = null
            if (UsbLink.usbConnected) (ctx as? android.app.Activity)?.finish()
            else if (fle.conn == Conn.CONNECTED) fle.disconnect()
        }
        // Hard gate — no FoxFW (or pre-2.1) = no app.
        AlertDialog(
            onDismissRequest = { /* non-dismissable: this app only works on FoxFW */ },
            title = { Text("FoxFW required", color = Fox.crit) },
            text = {
                Text(
                    if (r.isFoxFw)
                        "This Flipper runs FoxFW ${r.version ?: "?"}, but the companion needs FoxFW v2.1 or newer. Please update FoxFW on your Flipper Zero to continue."
                    else
                        "This companion works only with FoxFW. Please install FoxFW on your Flipper Zero to continue.",
                    color = Fox.fg, fontSize = 13.sp, lineHeight = 18.sp,
                )
            },
            confirmButton = { TextButton(onClick = { openFoxFw() }) { Text("Get FoxFW", color = Fox.amber) } },
            containerColor = Fox.surface,
        )
    } else if (!r.ioInstalled && !ioDismissed) {
        val scope = rememberCoroutineScope()
        var repairing by remember { mutableStateOf(false) }
        var repairMsg by remember { mutableStateOf<String?>(null) }
        fun repair() {
            if (repairing) return
            repairing = true; repairMsg = "Repairing — pushing the companion app to your Flipper…"
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { ctx.assets.open(FoxGate.IO_FAP.substringAfterLast('/')).readBytes() }.getOrNull()
                }
                if (bytes == null) { repairing = false; repairMsg = "Couldn't read the bundled app — use Re-install instead."; return@launch }
                installProgress = 0f
                val res = withContext(Dispatchers.IO) { FoxGate.installBundled(bytes) { installProgress = it } }
                installProgress = null
                repairing = false
                if (res.endsWith("OK")) { repairMsg = "Repaired — companion app restored. You're good to go."; ioDismissed = true }
                else repairMsg = "Repair failed ($res). Try Re-install."
            }
        }
        AlertDialog(
            onDismissRequest = { ioDismissed = true },
            title = { Text("Companion app missing", color = Fox.amber) },
            text = {
                Text(
                    repairMsg ?: ("The FoxFW companion app isn't on this Flipper (it ships with FoxFW, so it looks " +
                        "like it was removed). Repair drops it back on in seconds; Re-install opens the firmware page. " +
                        "Most actions need it — it runs quietly in the background to bridge the app to your Flipper."),
                    color = Fox.fg, fontSize = 13.sp, lineHeight = 18.sp,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = !repairing, onClick = { repair() }) { Text(if (repairing) "Repairing…" else "Repair", color = Fox.amber) }
                    TextButton(enabled = !repairing, onClick = { GateNav.openFwUpdate = true; ioDismissed = true }) { Text("Re-install", color = Fox.amber) }
                }
            },
            dismissButton = { TextButton(onClick = { ioDismissed = true }) { Text("Later", color = Fox.muted) } },
            containerColor = Fox.surface,
        )
    }
}
