package com.foxfw.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Session-scoped cache of daemon reads, so navigating between screens doesn't re-launch the
 * companion FAP every time (each launch flashes the Flipper's loader wheel). Filled once per
 * connection; screens read from here instead of fetching on every composition. A manual refresh
 * (the RECEIVER card's refresh icon) and an apply still update it.
 *
 * Lives for the process lifetime: values survive tab navigation and reconnects within a session,
 * and reset only when the app is closed and reopened (new process).
 */
object CompanionCache {
    var rx by mutableStateOf<ReceiverStatus?>(null)              // cc1101 / esp32 / apps / SD, per connection
    var deviceDetail by mutableStateOf<List<Pair<String, String>>?>(null)  // device_info k:v from the DEVINFO one-shot — per connection
    var powerDetail by mutableStateOf<List<Pair<String, String>>?>(null)   // info power k:v from the DEVINFO one-shot — per connection
    var protocols by mutableStateOf<Int?>(null)                 // firmware protocol count — sticky all session
    var statsAnimated by mutableStateOf(false)                 // the stat-row count-up plays once per session
    var settings by mutableStateOf<FoxSettings.Cfg?>(null)      // last read/applied device settings, per connection
    var hw by mutableStateOf<String?>(null)                     // hardware id (e.g. "15.F7B9C6") — static, session-sticky
    var radioFw by mutableStateOf<String?>(null)               // radio/BLE stack FW (e.g. "1.20.0") — static, session-sticky
    var fwVersion by mutableStateOf<String?>(null)             // installed FoxFW version (e.g. "2.0.13") — static, session-sticky
    var fwLatest by mutableStateOf<String?>(null)              // latest released FoxFW tag (e.g. "v2.1") from FwRepo
    var wallpapers by mutableStateOf<Int?>(null)              // count of .xbm in /ext/wallpapers — session-sticky
    var savedSubs by mutableStateOf<Int?>(null)              // count of .sub under /ext/subghz (recursive) on the Flipper SD — session-sticky
    var fwInstallDate by mutableStateOf<String?>(null)         // firmware build/install date from device_info — static, session-sticky
    var connectedAtMs by mutableStateOf<Long?>(null)           // wall-clock ms when this connection came up — drives the live uptime tile
    internal var espDetect by mutableStateOf<EspDetect?>(null)  // DEVICE-page ESP32 identity (full tri-state), per connection; EspDetect is internal
    var espFwName by mutableStateOf<String?>(null)             // detected ESP32 firmware label: FoxFW / Marauder / Bruce / Unsupported
    var primed by mutableStateOf(false)                        // first DEVINFO load finished for this connection: other tabs unlock
    var gateDone by mutableStateOf(false)                      // FoxGate check (and any companion install) finished for this connection
    var companionJustInstalled = false                         // the companion was (re)installed on this connection: its first run is slower
    var reinstallTick by mutableStateOf(0)                     // bumped when a launch failed because the companion FAP is gone from the SD
    var reinstallsThisLink = 0

    suspend fun awaitDeviceDetail(minMs: Int = 6000) {
        var waited = 0
        while (deviceDetail == null && (waited < minMs || !gateDone) && waited < 120_000) {
            kotlinx.coroutines.delay(150); waited += 150
        }
    }

    /** Connection dropped: drop per-connection reads. The protocol count stays (firmware is fixed). */
    fun onDisconnected() {
        rx = null
        deviceDetail = null
        powerDetail = null
        settings = null
        espDetect = null
        espFwName = null
        connectedAtMs = null
        primed = false
        gateDone = false
        companionJustInstalled = false
        reinstallsThisLink = 0
        CompanionLink.onDisconnected()
        Esp32Hub.onFlipperLinkLost()
    }
}
