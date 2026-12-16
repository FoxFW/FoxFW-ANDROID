package com.foxfw.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foxfw.companion.ui.Eyebrow
import com.foxfw.companion.ui.Fox
import com.foxfw.companion.ui.FoxCard
import com.foxfw.companion.ui.FoxMono
import com.foxfw.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MIFARE Classic Darkside recovery. Runs the Flipper's darkside acquisition (foxnfc darkside) on
 * block 0 / key A — the attack that needs no known key — then recovers candidate 48-bit keys
 * on-phone with the bundled native solver (ChamCrypto.darksideFox) and verifies each against the
 * card. Mirrors FoxDen's Darkside tab. Needs FoxFW (foxnfc) on the Flipper, over the companion CLI
 * bridge (BLE or USB). Darkside is probabilistic — a clean capture can take a couple of runs.
 */
private const val DS_USER_DICT = "/ext/nfc/assets/mf_classic_dict_user.nfc"

@Composable
fun DarksideScreen(fle: FlipperBle, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val cli = remember { FlipperCli() }
    val results = remember { mutableStateListOf<String>() }
    var verifiedKey by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("Place a MIFARE Classic card on the Flipper, then Attack.") }
    var busyDict by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }

    fun attack() {
        if (running) { running = false; stopping = true; return }
        if (!ChamCrypto.available) { status = "The native key solver isn't available on this device."; return }
        if (!cli.connected) { status = "Connect the Flipper (Device tab) first."; return }
        running = true; results.clear(); verifiedKey = null; progress = 0
        job = scope.launch(Dispatchers.IO) {
            CompanionLink.radioBusy = true
            try {
            withContext(Dispatchers.Main) { status = "Launching darkside on the Flipper…" }
            if (!cli.streamStart("CLISTREAM foxnfc darkside 0 A")) {
                withContext(Dispatchers.Main) { status = "Couldn't launch darkside — reconnect the Flipper and retry."; running = false }
                return@launch
            }
            var lastHb = System.currentTimeMillis()
            var term: String? = null
            while (running) {
                val now = System.currentTimeMillis()
                if (now - lastHb >= 2000) { cli.streamHeartbeat(); lastHb = now }
                val outStr = cli.streamReadOut() ?: ""
                val prog = Regex("FOXNFC:DSPROG:(\\d+)").findAll(outStr).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
                if (prog != null) {
                    val pct = (prog * 100 / 20000).coerceIn(0, 99)
                    withContext(Dispatchers.Main) { progress = pct; status = "Attacking… $pct%  (attempt $prog / 20000)" }
                }
                val tl = outStr.split("\n").map { it.trim() }
                    .firstOrNull { it.startsWith("FOXNFC:DARKSIDE:") || it.startsWith("FOXNFC:DSFAIL:") || it.startsWith("FOXNFC:ERR:") }
                if (tl != null) { term = tl; break }
                if (outStr.contains("<FOXSTREAMEND>")) break
                delay(700)
            }
            cli.streamStop()
            delay(3500)
            if (term == null) {
                withContext(Dispatchers.Main) { status = "Stopped."; running = false }
                return@launch
            }
            if (term!!.startsWith("FOXNFC:ERR:") || term!!.startsWith("FOXNFC:DSFAIL:")) {
                withContext(Dispatchers.Main) {
                    status = if (term!!.contains("NOCARD")) "No card on the Flipper's HF antenna."
                        else "No key recovered — darkside needs a card that leaks encrypted NACKs; try again."
                    running = false
                }
                return@launch
            }
            val p = term!!.removePrefix("FOXNFC:DARKSIDE:").split(":")
            if (p.size < 5) {
                withContext(Dispatchers.Main) { status = "Malformed darkside reply."; running = false }
                return@launch
            }
            val uid = p[0].toLongOrNull(16)?.toInt() ?: 0
            val nt = p[1].toLongOrNull(16)?.toInt() ?: 0
            val nrpfx = p[2].toLongOrNull(16)?.toInt() ?: 0
            val parInfo = runCatching { java.lang.Long.parseUnsignedLong(p[3], 16) }.getOrDefault(0L)
            val ksInfo = runCatching { java.lang.Long.parseUnsignedLong(p[4], 16) }.getOrDefault(0L)
            withContext(Dispatchers.Main) { status = "Solving darkside (crypto1)…" }
            val cands = ChamCrypto.darksideFox(uid, nt, nrpfx, parInfo, ksInfo) ?: LongArray(0)
            if (cands.isEmpty()) {
                withContext(Dispatchers.Main) { status = "No candidates from this capture — run it again."; running = false }
                return@launch
            }
            withContext(Dispatchers.Main) { status = "Verifying ${cands.size} candidate(s) on the card…" }
            var verified: String? = null
            for (c in cands) {
                val hex = "%012X".format(c and 0xFFFFFFFFFFFFL)
                val r = cli.exchange("foxnfc read 0 A $hex", 5000) ?: ""
                if (r.contains("FOXNFC:READ:")) { verified = hex; break }
                if (r.contains("FOXNFC:ERR:NOCARD")) break
            }
            withContext(Dispatchers.Main) {
                results.clear()
                if (verified != null) {
                    verifiedKey = verified
                    results.add(verified!!)
                    status = "Recovered key A for block 0: $verified"
                } else {
                    cands.forEach { results.add("%012X".format(it and 0xFFFFFFFFFFFFL)) }
                    status = "${cands.size} candidate(s) — none verified (card may have moved). Keep the card still and retry."
                }
                running = false
            }
            } finally {
                CompanionLink.radioBusy = false
                withContext(Dispatchers.Main) { running = false; stopping = false }
            }
        }
    }

    fun addToDict() {
        if (results.isEmpty() || busyDict) return
        busyDict = true; status = "Updating the user dictionary…"
        scope.launch {
            try {
                val existing = fle.storageRead(DS_USER_DICT)?.toString(Charsets.UTF_8) ?: ""
                val have = existing.split("\n").map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toMutableSet()
                val add = results.map { it.uppercase() }.distinct().filter { it !in have }
                if (add.isEmpty()) { status = "Those keys are already in the dictionary."; return@launch }
                fle.storageMkdir("/ext/nfc/assets")
                val merged = buildString {
                    append(existing.trimEnd('\n'))
                    if (existing.isNotBlank()) append("\n")
                    append(add.joinToString("\n")); append("\n")
                }.trimStart('\n')
                val ok = fle.storageWrite(DS_USER_DICT, merged.toByteArray(), null)
                status = if (ok) "Added ${add.size} key(s) to the user dictionary."
                else "Couldn't write the dictionary (is the Flipper on its desktop?)."
            } catch (e: Exception) { status = "Dictionary update failed: ${e.message}" } finally { busyDict = false }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Darkside", color = Fox.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Eyebrow("MIFARE CLASSIC · NO KNOWN KEY")
            }
            Pill(if (cli.connected) "FLPR" else "offline", if (cli.connected) Fox.live else Fox.muted,
                if (cli.connected) Fox.liveDim else Fox.line)
        }

        FoxCard {
            Text("The darkside attack recovers a key A on block 0 from a card's encrypted-NACK parity " +
                "leak — no known key, no reader needed. The Flipper collects the capture; the phone " +
                "solves it and verifies against the card. It runs up to 20,000 attempts and can take " +
                "several minutes (live progress is shown); a clean key can take a couple of runs. Needs FoxFW on the Flipper.",
                color = Fox.faint, fontFamily = FoxMono, fontSize = 10.sp, lineHeight = 14.sp)
        }

        DsBtn(when { stopping -> "Stopping…"; running -> "■ Stop  ($progress%)"; else -> "⚡ Attack block 0 (key A)" }, Modifier.fillMaxWidth(), accent = true, enabled = !stopping) { attack() }

        Text(status, color = if (verifiedKey != null) Fox.live else Fox.faint, fontFamily = FoxMono, fontSize = 11.sp, lineHeight = 15.sp)

        if (results.isNotEmpty()) FoxCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow(if (verifiedKey != null) "RECOVERED KEY" else "CANDIDATES")
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    results.forEach { k ->
                        Text(k, color = if (verifiedKey == k) Fox.live else Fox.amber, fontFamily = FoxMono, fontSize = 12.sp)
                    }
                }
                DsBtn(if (busyDict) "…" else "Add to dictionary", Modifier.fillMaxWidth(), accent = false) { addToDict() }
            }
        }
    }
}

@Composable
private fun DsBtn(label: String, modifier: Modifier = Modifier, accent: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (accent) Fox.amberDim else Color.Transparent)
            .border(1.dp, if (accent) Fox.amber else Fox.line, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = (if (accent) Fox.amber else Fox.fg).copy(alpha = if (enabled) 1f else 0.5f), fontFamily = FoxMono, fontSize = 13.sp) }
}
