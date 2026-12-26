package com.foxfw.companion

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Runs Flipper CLI commands through the Fox companion IO daemon (fox_companion_io.fap) over whatever
 * Flipper link is live — BLE or USB-to-Flipper ([FlipperTransport.active]) — using the same proven
 * file-staging RPC path as the ESP32 relay: stage "CLI <command>" to the daemon's command file,
 * launch the daemon once, read the board's reply back. Works over Bluetooth; USB is just faster.
 *
 * Request/response per command. The daemon runs the command on the Flipper and writes its output to
 * the out file. Needs the fox_companion_io daemon FAP on the Flipper (firmware side); until that
 * ships, [run] reports that the companion IO app is missing rather than hanging.
 */
class FlipperCli {
    companion object {
        const val FAP = "/ext/apps/System/fox_android_companion.fap"
        const val DIR = "/ext/apps_data/fox_companion"
        const val CMD = "$DIR/cmd.txt"
        const val OUT = "$DIR/out.txt"
        const val WELCOME = "$DIR/welcome.txt"
        const val STOP = "$DIR/stop"
        const val HB = "$DIR/hb"
        const val DEFAULT_CAPTURE_MS = 2500

        // Only one companion daemon command can run at a time (it holds the Flipper loader
        // lock). Serialize EVERY FlipperCli instance app-wide through this one lock so commands
        // from different screens (Darkside, FM11, Tag Maker) and the background status poll can
        // never overlap and desync the RPC session.
        private val daemonLock = Mutex()

        /** When the companion last answered. It needs a moment to close after that, and a launch inside
         *  that window is refused as "loader busy" even though the Flipper is on its desktop. */
        @Volatile private var lastReplyAt = 0L
        private const val CLOSING_WINDOW_MS = 4000L
    }

    private var lineCb: ((String) -> Unit)? = null
    private val mutex = Mutex()

    val connected: Boolean get() = FlipperTransport.active?.connected == true
    fun onLine(cb: (String) -> Unit) { lineCb = cb }

    /**
     * One-shot launch: stage [line]+[captureMs] to cmd.txt, launch the daemon for THIS command only,
     * and return its reply (or null). The daemon runs the command and exits immediately, so the
     * Flipper's loader is free again straight after. If [link].appStart returns false the loader is
     * busy (another app is open on the Flipper) — nothing is left running — and we surface that as
     * access-denied instead of hanging.
     */
    private suspend fun oneShot(link: FlipperLink, line: String, captureMs: Int, report: Boolean = true, outFile: String = OUT): String? =
        daemonLock.withLock {
            link.storageMkdir(DIR)
            link.storageDelete(outFile, false)
            if (!link.storageWrite(CMD, "$line\n$captureMs\n".toByteArray(Charsets.UTF_8))) return@withLock null
            var started = link.appStart(FAP, DIR)
            while (!started && System.currentTimeMillis() - lastReplyAt < CLOSING_WINDOW_MS) {
                delay(300)
                started = link.appStart(FAP, DIR)
            }
            if (!started) {
                if (CompanionCache.gateDone && CompanionCache.reinstallsThisLink < 2 && !link.storageStat(FAP)) {
                    CompanionCache.reinstallsThisLink++
                    CompanionCache.reinstallTick++
                    return@withLock null
                }
                if (report) CompanionLink.report(false)
                return@withLock null
            }  // loader busy
            var waited = 0
            try {
                while (waited < captureMs + 6000) {
                    delay(400); waited += 400
                    val out = link.storageRead(outFile)
                    if (out != null) {
                        lastReplyAt = System.currentTimeMillis()
                        if (report) CompanionLink.report(true)
                        if (outFile != OUT) link.storageDelete(outFile, false)   // welcome.txt: read then delete on the Flipper too
                        return@withLock String(out, Charsets.UTF_8)
                    }
                }
            } catch (e: CancellationException) {
                // The page was left or Stop was tapped mid-command: tell the companion to finish now, so the
                // Flipper isn't stuck behind it for the rest of a long sniff.
                if (line.startsWith("ESP32 ")) withContext(NonCancellable) {
                    link.storageWrite(STOP, byteArrayOf('x'.code.toByte()))
                    lastReplyAt = System.currentTimeMillis()
                }
                throw e
            }
            if (report) CompanionLink.report(false)   // launched but no reply in time
            null
        }

    /**
     * Send one Flipper CLI [command] and feed each reply line to the [onLine] callback. Serialized so
     * concurrent sends don't interleave on the single RPC channel. Relaunches once if the daemon idled.
     */
    suspend fun run(command: String, captureMs: Int = DEFAULT_CAPTURE_MS): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val link = FlipperTransport.active
            if (link == null) { lineCb?.invoke("[cli] no Flipper link — connect it on the Device tab"); return@withContext }
            val out = oneShot(link, "CLI $command", captureMs)
            if (out != null) {
                out.split('\n').forEach { val t = it.trimEnd(); if (t.isNotEmpty()) lineCb?.invoke(t) }
                Log.i("FoxCli", "cmd='$command' out=${out.length}")
            } else {
                lineCb?.invoke("[cli] Flipper busy — return it to its desktop, then retry")
            }
        }
    }

    /** Generic one-shot daemon exchange: write "<line>\n<ms>\n", return the reply text (or null). */
    suspend fun exchange(line: String, captureMs: Int = 2500): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val link = FlipperTransport.active ?: return@withContext null
            oneShot(link, line, captureMs)
        }
    }

    /** Like [exchange] but reads a named daemon out-file (e.g. welcome.txt) instead of out.txt. */
    private suspend fun exchangeFile(line: String, captureMs: Int, outFile: String): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val link = FlipperTransport.active ?: return@withContext null
            oneShot(link, line, captureMs, outFile = outFile)
        }
    }

    /** Like [exchange] but never touches the companion access banner / command bank — for per-command
     *  relays (e.g. ESP32) where a no-reply is a normal, local outcome shown in the console, not a
     *  config-sync failure that should pop the global banner. */
    suspend fun exchangeQuiet(line: String, captureMs: Int = 2500): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val link = FlipperTransport.active ?: return@withContext null
            oneShot(link, line, captureMs, report = false)
        }
    }

    /** DEVICE receiver status via the daemon RXSTATUS channel (ext CC1101 + ESP32 Fox-FW probe). */
    suspend fun receiverStatus(captureMs: Int = 3000): ReceiverStatus? {
        val out = exchange("RXSTATUS", captureMs) ?: return null
        fun field(k: String) = Regex("$k=(\\w+)").find(out)?.groupValues?.get(1)
        return ReceiverStatus(
            field("cc1101") ?: "wait",
            field("esp32") ?: "wait",
            field("protocols")?.toIntOrNull(),
            field("apps")?.toIntOrNull(),
            field("sd_used_kb")?.toLongOrNull(),
            field("sd_total_kb")?.toLongOrNull(),
        )
    }

    /**
     * #329 one-shot DEVICE page: the daemon DEVINFO channel returns device_info + `info power` +
     * the RXSTATUS bundle in a single reply (one companion launch = one loader-wheel), split by
     * ===device_info=== / ===power=== / ===rxstatus=== markers. Returns null if the channel isn't
     * understood (older firmware) so the caller can fall back to the per-call RPC path.
     */
    suspend fun deviceInfoOneShot(captureMs: Int = 6000): DeviceInfoOneShot? {
        // #356: one WELCOME launch -> welcome.txt carries device_info + power + rxstatus + counts.
        // null (unknown channel on other/old firmware, or no file in time) -> callers fall back to RPC.
        val out = exchangeFile("WELCOME", captureMs, WELCOME) ?: return null
        fun section(name: String): String {
            val tag = "===$name==="
            val start = out.indexOf(tag)
            if (start < 0) return ""
            val from = start + tag.length
            val next = out.indexOf("===", from)
            return if (next < 0) out.substring(from) else out.substring(from, next)
        }
        fun kv(block: String): List<Pair<String, String>> =
            block.lineSequence().mapNotNull { line ->
                val i = line.indexOf(':')
                if (i <= 0) return@mapNotNull null
                val k = line.substring(0, i).trim()
                val v = line.substring(i + 1).trim()
                if (k.isEmpty()) null else k to v
            }.toList()
        val dev = kv(section("device_info"))
        val pwr = kv(section("power"))
        val rxBlock = section("rxstatus")
        fun field(k: String) = Regex("$k=(\\w+)").find(rxBlock)?.groupValues?.get(1)
        // If neither device keys nor the rxstatus line came back, the channel was not handled.
        if (dev.isEmpty() && field("cc1101") == null) return null
        val rx = ReceiverStatus(
            field("cc1101") ?: "wait",
            field("esp32") ?: "wait",
            field("protocols")?.toIntOrNull(),
            field("apps")?.toIntOrNull(),
            field("sd_used_kb")?.toLongOrNull(),
            field("sd_total_kb")?.toLongOrNull(),
        )
        val countsBlock = section("counts")
        fun count(k: String) = Regex("$k=(\\d+)").find(countsBlock)?.groupValues?.get(1)?.toIntOrNull()
        return DeviceInfoOneShot(dev, pwr, rx, count("subs"), count("wallpapers"))
    }

    /**
     * Continuous streaming (task #251): launch the daemon's CLISTREAM channel once — it runs
     * `subghz rx_foxden` resident and appends each <FOXRX cnt=N> block to out.txt live — then the
     * caller polls [streamReadOut], sends [streamHeartbeat] every couple of seconds, and ends it
     * with [streamStop]. The heartbeat is the force-close backstop: if the app dies the daemon
     * stops rx_foxden on its own after the beats go stale. Not mutex-guarded: the listener service
     * is the single owner of the stream for its lifetime.
     */
    suspend fun streamStart(command: String): Boolean = withContext(Dispatchers.IO) {
        val link = FlipperTransport.active ?: return@withContext false
        link.storageMkdir(DIR)
        link.storageDelete(OUT, false)
        link.storageDelete(STOP, false)
        link.storageDelete(HB, false)
        link.appStartSafe(FAP, command)
    }

    suspend fun streamReadOut(): String? = withContext(Dispatchers.IO) {
        val link = FlipperTransport.active ?: return@withContext null
        link.storageRead(OUT)?.let { String(it, Charsets.UTF_8) }
    }

    suspend fun streamHeartbeat() {
        withContext(Dispatchers.IO) {
            FlipperTransport.active?.storageWrite(HB, byteArrayOf('x'.code.toByte()))
        }
    }

    suspend fun streamStop() {
        withContext(Dispatchers.IO) {
            FlipperTransport.active?.storageWrite(STOP, byteArrayOf('x'.code.toByte()))
            // Stamp when the resident fox_cli_stream FAP was told to stop so FlipperRf.freeLoader() can
            // wait out its fixed drain + loader unload before a TX appStart (else the TX fires into a
            // still-held loader and reports "didn't transmit").
            CaptureListener.streamStopAt = System.currentTimeMillis()
        }
    }
}

/**
 * cc1101Ext: "ready"/"wait"; esp32: "fox"/"notfox"/"none"/"wait"; protocols: live firmware count.
 * apps: installed .fap count; sdUsedKb/sdTotalKb: SD usage in KiB. All null if the daemon is older
 * or the field was absent.
 */
data class ReceiverStatus(
    val cc1101Ext: String,
    val esp32: String,
    val protocols: Int? = null,
    val apps: Int? = null,
    val sdUsedKb: Long? = null,
    val sdTotalKb: Long? = null,
)

data class DeviceInfoOneShot(
    val deviceDetail: List<Pair<String, String>>,
    val powerDetail: List<Pair<String, String>>,
    val rx: ReceiverStatus,
    val subs: Int? = null,
    val wallpapers: Int? = null,
)
