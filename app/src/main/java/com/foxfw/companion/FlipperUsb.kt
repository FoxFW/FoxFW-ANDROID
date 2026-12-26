package com.foxfw.companion

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeoutException

/**
 * CDC-ACM link to a Flipper over USB. Implements the same [FlipperLink] RPC surface as
 * [FlipperBle], so FlipperRf works identically over a cable. Opens the virtual COM port, sends
 * `start_rpc_session`, then exchanges the same varint-delimited PB_Main stream (shared
 * [RpcReassembler] + [Proto]). Device-verified at V1.
 */
class FlipperUsb(private val mgr: UsbManager, private val device: UsbDevice) : FlipperLink {
    override val kind = LinkKind.USB

    @Volatile private var conn: UsbDeviceConnection? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    @Volatile private var running = false
    private var reader: Thread? = null
    @Volatile private var readReq: UsbRequest? = null
    private var ctrlIfId = 0

    /** Watchdog: two calls in a row with not one byte back from the Flipper = the session is dead. */
    @Volatile private var lastRxAt = 0L
    private val deadCalls = java.util.concurrent.atomic.AtomicInteger(0)

    private fun noteCall(startedAt: Long, answered: Boolean) {
        if (answered || lastRxAt >= startedAt) { deadCalls.set(0); return }
        if (deadCalls.incrementAndGet() >= 2 && running) { deadCalls.set(0); UsbLink.reset() }
    }

    private val pending = ConcurrentHashMap<Int, (Proto.RpcResp) -> Unit>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val reasm = RpcReassembler { msg ->
        val fb = Proto.parseScreenFrame(msg)
        if (fb != null) {
            main.post { ScreenState.onFrame(fb) }
        } else {
            val r = Proto.parseResponse(msg)
            pending[r.cmdId]?.invoke(r)
        }
    }

    private val inputExec = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun startScreenStream() {
        ScreenState.streaming = true
        inputExec.execute { writeRaw(Proto.startScreenStream()) }
    }

    fun stopScreenStream() {
        ScreenState.streaming = false
        inputExec.execute { writeRaw(Proto.stopScreenStream()) }
    }

    fun sendKey(key: Int, long: Boolean) {
        inputExec.execute {
            writeRaw(Proto.sendInput(key, Proto.TYPE_PRESS))
            Thread.sleep(10)
            writeRaw(Proto.sendInput(key, if (long) Proto.TYPE_LONG else Proto.TYPE_SHORT))
            Thread.sleep(10)
            writeRaw(Proto.sendInput(key, Proto.TYPE_RELEASE))
            Thread.sleep(14)
        }
    }

    override val connected: Boolean get() = running && conn != null

    /** Open the CDC port + start the RPC session. Returns false if the device isn't a usable CDC. */
    fun open(): Boolean {
        val c = mgr.openDevice(device) ?: return false
        var comm: UsbInterface? = null
        var data: UsbInterface? = null
        for (i in 0 until device.interfaceCount) {
            val itf = device.getInterface(i)
            when (itf.interfaceClass) {
                UsbConstants.USB_CLASS_COMM -> comm = itf
                UsbConstants.USB_CLASS_CDC_DATA -> data = itf
            }
        }
        val d = data ?: run { c.close(); return false }
        c.claimInterface(d, true)
        comm?.let { c.claimInterface(it, true) }
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null
        for (e in 0 until d.endpointCount) {
            val ep = d.getEndpoint(e)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep else outEp = ep
            }
        }
        if (inEp == null || outEp == null) { c.close(); return false }
        // CDC: raise DTR|RTS, set 115200 8N1 (baud is cosmetic for a VCP but some stacks require it).
        val ci = comm?.id ?: 0
        ctrlIfId = ci
        val lineCoding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0x00, 0x00, 0x08)
        c.controlTransfer(0x21, 0x20, 0, ci, lineCoding, lineCoding.size, 200)

        conn = c; epIn = inEp; epOut = outEp
        for (attempt in 0 until OPEN_ATTEMPTS) {
            if (attempt > 0) Thread.sleep(700L * attempt)
            if (startSession(c, ci)) { FlipperTransport.usb = this; return true }
            endSession()
        }
        return false
    }

    /** One try at a live RPC session. True only once the Flipper has answered a request over it. */
    private fun startSession(c: UsbDeviceConnection, ci: Int): Boolean {
        // Always start from a hung-up line: a session left over from last time would swallow the command.
        c.controlTransfer(0x21, 0x22, 0x00, ci, null, 0, 200)
        Thread.sleep(300)
        c.controlTransfer(0x21, 0x22, 0x03, ci, null, 0, 200)
        // The CDC endpoint is the Flipper CLI (text), not the RPC channel. Switch it into RPC mode,
        // then DRAIN the CLI banner + command echo + prompt before the protobuf reader starts — those
        // text bytes would otherwise be mis-parsed as varint message lengths and swallow every RPC
        // response (unlike BLE, which has a dedicated RPC characteristic with no CLI in front).
        // The Flipper builds its menu before the CLI starts, so the prompt can take a second or more.
        awaitPrompt(5000)
        writeRaw("start_rpc_session\r".toByteArray())
        drainInput(600)             // consume the echoed command + the mode-switch, leaving a clean stream
        reasm.reset()
        running = true
        reader = Thread { readLoop() }.also { it.isDaemon = true; it.start() }
        return answers(1500) || answers(1500)
    }

    private fun endSession() {
        running = false
        try { readReq?.cancel() } catch (_: Throwable) {}
        try { reader?.join(700) } catch (_: Throwable) {}
        reader = null
        pending.clear()
        hangUp()
    }

    /** Ask for the clock and wait for the reply: the cheapest proof that both directions work. */
    private fun answers(maxMs: Long): Boolean {
        val id = Proto.allocId()
        val got = java.util.concurrent.CountDownLatch(1)
        pending[id] = { got.countDown() }
        return try {
            writeRaw(Proto.getDateTimeRequest(id))
            got.await(maxMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } finally { pending.remove(id) }
    }

    /** Read CLI text until its prompt shows up. Sends one Enter if the line stays silent. */
    private fun awaitPrompt(maxMs: Int): Boolean {
        val c = conn ?: return false
        val ep = epIn ?: return false
        val buf = ByteArray(ep.maxPacketSize.coerceAtLeast(64))
        val seen = StringBuilder()
        val start = System.currentTimeMillis()
        var nudged = false
        while (System.currentTimeMillis() - start < maxMs) {
            val n = try { c.bulkTransfer(ep, buf, buf.size, 200) } catch (_: Throwable) { -1 }
            if (n > 0) {
                seen.append(String(buf, 0, n, Charsets.ISO_8859_1))
                if (seen.length > 4096) seen.delete(0, seen.length - 1024)
                if (">: " in seen) { drainInput(200); return true }
            } else if (!nudged && System.currentTimeMillis() - start > 2500) {
                nudged = true
                writeRaw("\r".toByteArray())
            }
        }
        return false
    }

    /** Read and discard CDC input until it goes quiet (~180ms idle) or [maxMs] elapses. Used to clear
     *  the CLI text that precedes RPC mode so the protobuf stream starts on a frame boundary. */
    private fun drainInput(maxMs: Int) {
        val c = conn ?: return
        val ep = epIn ?: return
        val buf = ByteArray(ep.maxPacketSize.coerceAtLeast(64))
        val start = System.currentTimeMillis()
        var lastData = start
        while (System.currentTimeMillis() - start < maxMs) {
            val n = try { c.bulkTransfer(ep, buf, buf.size, 60) } catch (_: Throwable) { -1 }
            val now = System.currentTimeMillis()
            if (n > 0) lastData = now else if (now - lastData > 180) break
        }
    }

    /** Drop DTR so the Flipper ends the RPC session on its side, as if the cable had been pulled. */
    fun hangUp() {
        try { conn?.controlTransfer(0x21, 0x22, 0x00, ctrlIfId, null, 0, 200) } catch (_: Throwable) {}
    }

    fun close() {
        running = false
        try { readReq?.cancel() } catch (_: Throwable) {}
        try { if (reader !== Thread.currentThread()) reader?.join(400) } catch (_: Throwable) {}
        try { conn?.close() } catch (_: Throwable) {}
        conn = null
        pending.clear()
        if (FlipperTransport.usb === this) FlipperTransport.usb = null
    }

    private fun readLoop() {
        val c = conn ?: return
        val ep = epIn ?: return
        // A queued UsbRequest, not bulkTransfer with a timeout: a timed-out bulkTransfer can throw away a
        // packet that was already arriving, and one lost packet leaves every later reply unreadable.
        val req = UsbRequest()
        if (!req.initialize(c, ep)) return
        readReq = req
        val buf = ByteBuffer.allocate(ep.maxPacketSize.coerceAtLeast(64))
        var queued = false
        try {
            while (running) {
                if (!queued) {
                    buf.clear()
                    queued = req.queue(buf)
                    if (!queued) { Thread.sleep(50); continue }
                }
                val done = try { c.requestWait(300) } catch (_: TimeoutException) { continue }
                queued = false
                if (done == null) { Thread.sleep(50); continue }
                val n = buf.position()
                if (n <= 0) continue
                lastRxAt = System.currentTimeMillis()
                // a malformed frame must not throw out of this plain Thread (no uncaught handler = app dies)
                try { reasm.feed(buf.array().copyOf(n)) } catch (t: Throwable) {
                    android.util.Log.w("FlipperUsb", "dropped a bad frame", t)
                }
            }
        } catch (t: Throwable) {
            if (running) android.util.Log.w("FlipperUsb", "reader stopped", t)
        } finally {
            readReq = null
            try { req.close() } catch (_: Throwable) {}
        }
    }

    private companion object {
        const val OPEN_ATTEMPTS = 3
    }

    private val writeLock = Any()

    private fun writeRaw(b: ByteArray) = synchronized(writeLock) { writeRawLocked(b) }

    private fun writeRawLocked(b: ByteArray) {
        val c = conn ?: return
        val ep = epOut ?: return
        var off = 0
        while (off < b.size) {
            val end = minOf(off + 4096, b.size)
            val chunk = if (off == 0 && end == b.size) b else b.copyOfRange(off, end)
            if (c.bulkTransfer(ep, chunk, chunk.size, 1500) < 0) return
            off = end
        }
    }

    /** writeRaw off the caller's thread — the bulkTransfer loop blocks up to 1.5 s/chunk and callers
     *  (e.g. FwUpdate) invoke from the Main dispatcher, which would ANR on a multi-MB transfer. */
    private suspend fun send(b: ByteArray) = withContext(Dispatchers.IO) { writeRaw(b) }

    private suspend fun rpcCall(timeoutMs: Long, build: (Int) -> ByteArray): Proto.RpcResp? {
        val id = Proto.allocId()
        val done = CompletableDeferred<Proto.RpcResp>()
        pending[id] = { r -> if (!r.hasNext) { pending.remove(id); done.complete(r) } }
        val t0 = System.currentTimeMillis()
        return try {
            send(build(id))
            withTimeoutOrNull(timeoutMs) { done.await() }.also { noteCall(t0, it != null) }
        } finally { pending.remove(id) }
    }

    override suspend fun returnToDesktop() {
        repeat(4) { sendKey(Proto.KEY_BACK, false); kotlinx.coroutines.delay(130) }
        kotlinx.coroutines.delay(250)
    }

    override suspend fun appStart(name: String, args: String): Boolean =
        rpcCall(12000) { id -> Proto.appStart(id, name, args) }?.status == 0

    /** Like [rpcCall] but accumulates every response in a hasNext stream (for KV info replies). */
    private suspend fun rpcCallStream(timeoutMs: Long, build: (Int) -> ByteArray): List<Proto.RpcResp>? {
        val id = Proto.allocId()
        val acc = java.util.Collections.synchronizedList(ArrayList<Proto.RpcResp>())
        val done = CompletableDeferred<Unit>()
        pending[id] = { r -> acc.add(r); if (!r.hasNext) { pending.remove(id); done.complete(Unit) } }
        return try {
            send(build(id))
            if (withTimeoutOrNull(timeoutMs) { done.await() } == null) null else ArrayList(acc)
        } finally { pending.remove(id) }
    }

    override suspend fun storageStat(path: String): Boolean =
        rpcCall(8000) { id -> Proto.statRequest(id, path) }?.status == 0

    override suspend fun deviceInfo(): List<Pair<String, String>>? {
        val rs = rpcCallStream(12000) { id -> Proto.deviceInfoRequest(id) } ?: return null
        return rs.mapNotNull { r -> r.contentBytes?.takeIf { r.contentField == 33 }?.let { Proto.parseKeyValue(it) } }
    }

    override suspend fun powerInfo(): List<Pair<String, String>>? {
        val rs = rpcCallStream(12000) { id -> Proto.powerInfoRequest(id) } ?: return null
        return rs.mapNotNull { r -> r.contentBytes?.takeIf { r.contentField == 45 }?.let { Proto.parseKeyValue(it) } }
    }

    override suspend fun getDateTime(): Proto.DateTime? {
        val r = rpcCall(10000) { id -> Proto.getDateTimeRequest(id) } ?: return null
        return r.contentBytes?.takeIf { r.contentField == 36 }?.let { Proto.parseDateTime(it) }
    }

    override suspend fun storageMkdir(path: String): Boolean =
        rpcCall(10000) { id -> Proto.mkdirRequest(id, path) }?.status == 0

    override suspend fun storageDelete(path: String, recursive: Boolean): Boolean =
        rpcCall(10000) { id -> Proto.deleteRequest(id, path, recursive) } != null
    override suspend fun storageRename(oldPath: String, newPath: String): Boolean =
        rpcCall(10000) { id -> Proto.renameRequest(id, oldPath, newPath) }?.status == 0
    override suspend fun storageBackupCreate(archivePath: String): Boolean =
        rpcCall(60000) { id -> Proto.backupCreateRequest(id, archivePath) }?.status == 0
    override suspend fun storageBackupRestore(archivePath: String): Boolean =
        rpcCall(60000) { id -> Proto.backupRestoreRequest(id, archivePath) }?.status == 0
    override suspend fun systemUpdate(manifestPath: String): Int {
        val r = rpcCall(30000) { id -> Proto.updateRequest(id, manifestPath) } ?: return -1
        return r.contentBytes?.takeIf { r.contentField == 46 }?.let { Proto.parseUpdateCode(it) }
            ?: if (r.status == 0) 0 else 10
    }
    override suspend fun systemReboot(mode: Int) { send(Proto.rebootRequest(Proto.allocId(), mode)) }

    override suspend fun storageWrite(path: String, data: ByteArray, onProgress: ((Long, Long) -> Unit)?): Boolean {
        val id = Proto.allocId()
        val done = CompletableDeferred<Proto.RpcResp>()
        pending[id] = { r -> if (!r.hasNext) { pending.remove(id); done.complete(r) } }
        return try {
            // Hold the write lock for the whole has_next chain: another command landing between two
            // write frames makes the Flipper abort the write.
            withContext(Dispatchers.IO) {
                synchronized(writeLock) {
                    var off = 0; val chunk = 2048
                    if (data.isEmpty()) writeRawLocked(Proto.writeRequest(id, path, ByteArray(0), false))
                    while (off < data.size) {
                        val end = minOf(off + chunk, data.size)
                        writeRawLocked(Proto.writeRequest(id, path, data.copyOfRange(off, end), end < data.size))
                        off = end
                        onProgress?.invoke(off.toLong(), data.size.toLong())
                    }
                }
            }
            val r = withTimeoutOrNull(30000) { done.await() }
            r != null && r.status == 0
        } finally { pending.remove(id) }
    }

    override suspend fun storageRead(path: String): ByteArray? {
        val id = Proto.allocId()
        val buf = ByteArrayOutputStream()
        val done = CompletableDeferred<Proto.RpcResp>()
        pending[id] = { r -> r.readData?.let { buf.write(it) }; if (!r.hasNext) { pending.remove(id); done.complete(r) } }
        val t0 = System.currentTimeMillis()
        return try {
            send(Proto.readRequest(id, path))
            val r = withTimeoutOrNull(15000) { done.await() }
            noteCall(t0, r != null)
            if (r != null && r.status == 0) buf.toByteArray() else null
        } finally { pending.remove(id) }
    }

    override suspend fun storageList(path: String): List<Proto.FileEntry>? {
        val id = Proto.allocId()
        val acc = ArrayList<Proto.FileEntry>()
        val done = CompletableDeferred<Proto.RpcResp>()
        pending[id] = { r -> r.files?.let { acc.addAll(it) }; if (!r.hasNext) { pending.remove(id); done.complete(r) } }
        return try {
            send(Proto.listRequest(id, path))
            val r = withTimeoutOrNull(15000) { done.await() }
            if (r != null && r.status == 0) acc else null
        } finally { pending.remove(id) }
    }
}
