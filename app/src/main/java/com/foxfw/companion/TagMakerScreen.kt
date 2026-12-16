package com.foxfw.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foxfw.companion.ui.Eyebrow
import com.foxfw.companion.ui.Fox
import com.foxfw.companion.ui.FoxCard
import com.foxfw.companion.ui.FoxMono
import com.foxfw.companion.ui.Pill
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

@Composable
fun TagMakerScreen(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val flipperUp = FoxApplication.instance.ble.conn == Conn.CONNECTED
    val chamUp = FoxApplication.instance.chameleon.conn == Conn.CONNECTED

    var type by remember { mutableStateOf(TagType.NTAG215) }
    var backend by remember { mutableStateOf(Backend.AUTO) }
    var status by remember { mutableStateOf("Pick a type, fill the fields, then Emulate / Write / Clone.") }
    var busy by remember { mutableStateOf(false) }
    var readAnalysis by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    // editor fields
    var uidHex by remember { mutableStateOf("04 11 22 33 44 55 66") }
    var em4100 by remember { mutableStateOf("12 34 56 78 9A") }
    var hidFacility by remember { mutableStateOf("12") }
    var hidCard by remember { mutableStateOf("3456") }
    var ndefKind by remember { mutableStateOf("URL") }
    var ndefValue by remember { mutableStateOf("https://flipperzero.one") }
    var contactName by remember { mutableStateOf("Jane Doe") }
    var contactPhone by remember { mutableStateOf("+15551234567") }
    var contactEmail by remember { mutableStateOf("jane@example.com") }
    var advanced by remember { mutableStateOf(false) }
    val rawBlocks = remember { mutableStateListOf<String>() }
    var rawKind by remember { mutableStateOf("") }
    var mfcMagic by remember { mutableStateOf(false) }
    val cli = remember { FlipperCli() }
    var hfWriting by remember { mutableStateOf(false) }
    var hfProgress by remember { mutableStateOf(0) }
    var hfStatus by remember { mutableStateOf("") }

    fun buildSimple(): Tag? = try {
        when (type) {
            TagType.EM4100 -> LfTag.em4100(em4100)
            TagType.HID_PROX -> LfTag.hidH10301(
                hidFacility.trim().toInt(), hidCard.trim().toInt(),
            )
            TagType.NTAG213, TagType.NTAG215, TagType.NTAG216, TagType.MIFARE_ULTRALIGHT -> {
                val uid = uidHex.toBytes()
                require(uid.size == 7) { "NTAG/Ultralight UID must be 7 bytes (14 hex)" }
                val msg = when (ndefKind) {
                    "URL" -> NdefBuilder.uriRecord(ndefValue)
                    "Contact" -> NdefBuilder.vcardRecord(contactName, contactPhone, contactEmail)
                    else -> NdefBuilder.textRecord(ndefValue)
                }
                HfTag(type, uid, byteArrayOf(0x00, 0x44), 0x00, NdefBuilder.ntagPages(type, uid, msg))
            }
            TagType.MIFARE_CLASSIC_1K, TagType.MIFARE_CLASSIC_4K -> {
                val uid = uidHex.toBytes(); require(uid.size == 4 || uid.size == 7) { "MIFARE UID = 4 or 7 bytes" }
                HfTag(type, uid, byteArrayOf(0x00, 0x04), 0x08, genMfcBlocks(type, uid),
                    if (type == TagType.MIFARE_CLASSIC_4K) "4K" else "1K")
            }
            TagType.ISO14443_3A -> {
                val uid = uidHex.toBytes(); require(uid.size == 4 || uid.size == 7) { "UID = 4 or 7 bytes" }
                HfTag(type, uid, byteArrayOf(0x00, 0x44), 0x00)
            }
        }
    } catch (e: Throwable) { status = "⚠ ${e.message}"; null }

    fun buildFromRaw(): Tag? = try {
        when (type) {
            TagType.EM4100 -> LfTag(TagType.EM4100, rawBlocks[0].toBytes())
            TagType.HID_PROX -> LfTag(TagType.HID_PROX, rawBlocks[0].toBytes(), keyType = "H10301")
            TagType.MIFARE_CLASSIC_1K, TagType.MIFARE_CLASSIC_4K -> {
                val blocks = rawBlocks.map { it.toBytes() }
                val uid = blocks.firstOrNull()?.let { if (it.size >= 4) it.copyOfRange(0, 4) else it } ?: uidHex.toBytes()
                HfTag(type, uid, byteArrayOf(0x00, 0x04), 0x08, blocks,
                    if (type == TagType.MIFARE_CLASSIC_4K) "4K" else "1K")
            }
            TagType.MIFARE_ULTRALIGHT, TagType.NTAG213, TagType.NTAG215, TagType.NTAG216 ->
                HfTag(type, uidHex.toBytes(), byteArrayOf(0x00, 0x44), 0x00, rawBlocks.map { it.toBytes() })
            TagType.ISO14443_3A -> HfTag(type, rawBlocks[0].toBytes(), byteArrayOf(0x00, 0x44), 0x00)
        }
    } catch (e: Throwable) { status = "⚠ ${e.message}"; null }

    fun buildTag(): Tag? = if (advanced && rawBlocks.isNotEmpty()) buildFromRaw() else buildSimple()

    fun seedRaw() {
        val t = buildSimple() ?: return
        rawBlocks.clear()
        when (t) {
            is LfTag -> { rawKind = "lf"; rawBlocks.add(t.data.toHex()) }
            is HfTag -> when (type) {
                TagType.MIFARE_CLASSIC_1K, TagType.MIFARE_CLASSIC_4K -> { rawKind = "block"; t.blocks.forEach { rawBlocks.add(it.toHex()) } }
                TagType.MIFARE_ULTRALIGHT, TagType.NTAG213, TagType.NTAG215, TagType.NTAG216 -> { rawKind = "page"; t.blocks.forEach { rawBlocks.add(it.toHex()) } }
                else -> { rawKind = "uid"; rawBlocks.add(t.uid.toHex()) }
            }
        }
    }

    fun writeHfFlipper(magic: Boolean) {
        if (hfWriting) return
        val tag = buildTag() as? HfTag ?: run { status = "⚠ Build a tag first."; return }
        if (!cli.connected) { status = "Connect the Flipper (Device tab) first."; return }
        val isNtag = type == TagType.NTAG213 || type == TagType.NTAG215 ||
            type == TagType.NTAG216 || type == TagType.MIFARE_ULTRALIGHT
        val isMfc = type == TagType.MIFARE_CLASSIC_1K || type == TagType.MIFARE_CLASSIC_4K
        if (!isNtag && !isMfc) { status = "Flipper card-write is MIFARE Classic / NTAG only."; return }
        if (tag.blocks.isEmpty()) { status = "No block data to write."; return }
        hfWriting = true; hfProgress = 0; hfStatus = "Writing to card via the Flipper…"
        scope.launch {
            var okCount = 0; var failCount = 0; val total = tag.blocks.size
            for ((i, b) in tag.blocks.withIndex()) {
                if (!hfWriting) break
                hfProgress = (i + 1) * 100 / total
                if (isNtag && i <= 2) continue
                val hex = b.joinToString("") { "%02X".format(it) }
                if (hex.length != (if (isNtag) 8 else 32)) { failCount++; continue }
                val cmd = when {
                    isNtag -> "foxnfc nwrite $i $hex"
                    magic -> "foxnfc gen1a $i $hex"
                    else -> "foxnfc write $i A FFFFFFFFFFFF $hex"
                }
                val out = cli.exchange(cmd, 8000) ?: ""
                when {
                    out.contains("FOXNFC:NWRITE:OK") || out.contains("FOXNFC:GEN1A:OK") || out.contains("FOXNFC:WRITE:OK") -> okCount++
                    out.contains("FOXNFC:ERR:NOCARD") -> { hfWriting = false; hfStatus = "Aborted — no card on the Flipper (wrote $okCount)."; status = hfStatus; return@launch }
                    out.contains("FOXNFC:ERR:AUTH") && magic -> { hfWriting = false; hfStatus = "Not a gen1a magic card — try Normal (keyed)."; status = hfStatus; return@launch }
                    else -> failCount++
                }
                hfStatus = "Writing ${if (isNtag) "page" else "block"} ${i + 1}/$total…"
            }
            hfWriting = false
            hfStatus = "Wrote $okCount ${if (isNtag) "pages" else "blocks"}" + (if (failCount > 0) " ($failCount failed)." else ".")
            status = hfStatus
        }
    }

    fun backendFor(op: Op, tag: Tag): TagBackend? {
        // Read live connection state at call time (not a stale recomposition snapshot).
        val fUp = FoxApplication.instance.ble.conn == Conn.CONNECTED
        val cUp = FoxApplication.instance.chameleon.conn == Conn.CONNECTED
        return when (backend) {
            Backend.FLIPPER -> if (fUp && op in TagCaps.flipper(tag.type)) FlipperTagBackend else null
            Backend.CHAMELEON -> if (cUp && op in TagCaps.chameleon(tag.type)) ChameleonTagBackend else null
            Backend.AUTO -> when (TagCaps.pick(op, tag.type, fUp, cUp)) {
                Backend.FLIPPER -> FlipperTagBackend; Backend.CHAMELEON -> ChameleonTagBackend; else -> null
            }
        }
    }

    fun run(op: Op) {
        val tag = buildTag() ?: return
        val be = backendFor(op, tag) ?: run {
            val verb = op.name.lowercase()
            val capF = op in TagCaps.flipper(tag.type)
            val capC = op in TagCaps.chameleon(tag.type)
            status = if (!capF && !capC) {
                "No device can $verb a ${type.label}."
            } else {
                val who = listOfNotNull(
                    if (capF) "the Flipper (Device tab)" else null,
                    if (capC) "the ChameleonUltra (Tools → ChameleonUltra)" else null,
                ).joinToString(" or ")
                "Connect $who to $verb a ${type.label}."
            }
            return
        }
        busy = true; status = "${op.name.lowercase().replaceFirstChar { it.uppercase() }} via ${be.name}…"
        readAnalysis = emptyList()
        scope.launch {
            val res = when (op) {
                Op.EMULATE -> be.emulate(tag, 30000)
                Op.WRITE -> be.writeToBlank(tag)
                Op.READ -> be.read(type)
            }
            if (op == Op.READ && res.tag != null) {
                (res.tag as? LfTag)?.let { em4100 = it.data.toHex() }
                (res.tag as? HfTag)?.let { uidHex = it.uid.toHex() }
                (res.tag as? HfTag)?.let { readAnalysis = NfcParse.analyze(it) }
            }
            status = (if (res.ok) "✓ " else "✗ ") + res.message
            busy = false
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column { Text("Tag Maker", color = Fox.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Eyebrow("NFC / RFID · both devices") }
            Spacer(Modifier.weight(1f))
            Pill(if (busy) "Busy" else "Ready", if (busy) Fox.amber else Fox.live, if (busy) Fox.amberDim else Fox.liveDim, dot = true)
        }

        // type picker
        FoxCard { Column {
            Eyebrow("Type"); Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagType.values().forEach { t -> MChip(t.label, t == type) { type = t; if (advanced) seedRaw() } }
            }
        } }

        // editor
        FoxCard { Column {
            Eyebrow("Fields"); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MChip("Simple", !advanced) { advanced = false }
                MChip("Advanced", advanced) { advanced = true; seedRaw() }
            }
            Spacer(Modifier.height(8.dp))
            if (!advanced) when (type) {
                TagType.EM4100 -> {
                    Field("EM4100 ID (5 bytes)", em4100) { em4100 = it }
                    MChipRow("Randomize") { em4100 = ByteArray(5) { Random.nextInt(256).toByte() }.toHex() }
                }
                TagType.HID_PROX -> {
                    Field("Facility (0–255)", hidFacility) { hidFacility = it }
                    Spacer(Modifier.height(6.dp))
                    Field("Card (0–65535)", hidCard) { hidCard = it }
                }
                TagType.NTAG213, TagType.NTAG215, TagType.NTAG216, TagType.MIFARE_ULTRALIGHT -> {
                    Field("UID (7 bytes)", uidHex) { uidHex = it }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MChip("URL", ndefKind == "URL") { ndefKind = "URL" }
                        MChip("Text", ndefKind == "Text") { ndefKind = "Text" }
                        MChip("Contact", ndefKind == "Contact") { ndefKind = "Contact" }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (ndefKind == "Contact") {
                        Field("Name", contactName) { contactName = it }
                        Spacer(Modifier.height(6.dp))
                        Field("Phone", contactPhone) { contactPhone = it }
                        Spacer(Modifier.height(6.dp))
                        Field("Email", contactEmail) { contactEmail = it }
                    } else {
                        Field(if (ndefKind == "URL") "URL" else "Text", ndefValue) { ndefValue = it }
                    }
                    MChipRow("Random UID") { uidHex = (byteArrayOf(0x04) + ByteArray(6) { Random.nextInt(256).toByte() }).toHex() }
                }
                else -> {
                    Field("UID (4 or 7 bytes)", uidHex) { uidHex = it }
                    MChipRow("Random UID") { uidHex = ByteArray(4) { Random.nextInt(256).toByte() }.toHex() }
                }
            }
            if (advanced) RawEditor(rawKind, rawBlocks, { seedRaw() }) { i, v -> rawBlocks[i] = v }
        } }

        // backend
        FoxCard { Column {
            Eyebrow("Backend"); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MChip("Auto", backend == Backend.AUTO) { backend = Backend.AUTO }
                MChip("Flipper${if (!flipperUp) " ⌀" else ""}", backend == Backend.FLIPPER) { backend = Backend.FLIPPER }
                MChip("Chameleon${if (!chamUp) " ⌀" else ""}", backend == Backend.CHAMELEON) { backend = Backend.CHAMELEON }
            }
        } }

        // capability indicator — what each device can do with the selected type
        FoxCard { Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("${type.label} — who can do what")
                Spacer(Modifier.weight(1f))
                Text("⌀ = not connected", color = Fox.faint, fontFamily = FoxMono, fontSize = 8.sp)
            }
            Spacer(Modifier.height(8.dp))
            CapLine("Flipper", TagCaps.flipper(type), flipperUp)
            Spacer(Modifier.height(5.dp))
            CapLine("Chameleon", TagCaps.chameleon(type), chamUp)
        } }

        // actions (greyed by capability)
        val tagType = type
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val canEmu = (TagCaps.flipper(tagType) + TagCaps.chameleon(tagType)).contains(Op.EMULATE)
            val canWrite = (TagCaps.flipper(tagType) + TagCaps.chameleon(tagType)).contains(Op.WRITE)
            BtnWide("Emulate", canEmu && !busy, Modifier.weight(1f)) { run(Op.EMULATE) }
            BtnWide("Write", canWrite && !busy, Modifier.weight(1f)) { run(Op.WRITE) }
            BtnWide("Clone", !busy, Modifier.weight(1f)) { run(Op.READ) }
        }

        if (type == TagType.MIFARE_CLASSIC_1K || type == TagType.MIFARE_CLASSIC_4K) {
            FoxCard { Column {
                Eyebrow("Write to card · Flipper"); Spacer(Modifier.height(8.dp))
                run {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MChip("Magic (gen1a)", mfcMagic) { mfcMagic = true }
                        MChip("Normal (keyed)", !mfcMagic) { mfcMagic = false }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (mfcMagic) "Writes every block incl. block 0/UID — needs a gen1a magic card."
                        else "Default key FFFFFFFFFFFF — blank/factory card; block 0 only on gen2.",
                        color = Fox.faint, fontFamily = FoxMono, fontSize = 9.sp, lineHeight = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                BtnWide(if (hfWriting) "Writing… $hfProgress%" else "Write to card (Flipper)", !hfWriting, Modifier.fillMaxWidth()) {
                    writeHfFlipper(mfcMagic)
                }
                if (hfStatus.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Text(hfStatus, color = Fox.muted, fontFamily = FoxMono, fontSize = 10.sp) }
            } }
        }

        // preview
        buildTag()?.let { t ->
            FoxCard { Column {
                Eyebrow("Preview"); Spacer(Modifier.height(6.dp))
                Text(t.toFlipperFile().take(600), color = Fox.muted, fontFamily = FoxMono, fontSize = 9.sp, lineHeight = 12.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BtnWide("Save to library", true, Modifier.weight(1f)) {
                        val ok = TagLibrary.save(t); status = if (ok) "Saved to library." else "Save failed."
                    }
                    BtnWide("Self-test", !busy, Modifier.weight(1f)) {
                        val round = TagCodec.parseFlipperFile(t.toFlipperFile())
                        status = if (round != null && round == t) "✓ Self-test: round-trip OK." else "✗ Self-test: round-trip mismatch."
                    }
                }
            } }
        }

        // library
        val lib = TagLibrary.list()
        if (lib.isNotEmpty()) FoxCard { Column {
            Eyebrow("Library — ${lib.size}"); Spacer(Modifier.height(6.dp))
            lib.take(12).forEach { name ->
                Row(Modifier.fillMaxWidth().clickable {
                    TagLibrary.load(name)?.let { t ->
                        when (t) { is LfTag -> { type = t.type; em4100 = t.data.toHex() }
                            is HfTag -> { type = t.type; uidHex = t.uid.toHex() } }
                        status = "Loaded $name."
                    }
                }.padding(vertical = 5.dp)) {
                    Text(name, color = Fox.fg, fontFamily = FoxMono, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("load", color = Fox.amber, fontFamily = FoxMono, fontSize = 10.sp)
                }
            }
        } }

        FoxCard { Text(status, color = if (status.startsWith("✗")) Fox.crit else if (status.startsWith("⚠")) Fox.violet else Fox.muted, fontFamily = FoxMono, fontSize = 11.sp, lineHeight = 15.sp) }
        if (readAnalysis.isNotEmpty()) FoxCard { Column {
            Eyebrow("Read analysis")
            Spacer(Modifier.height(6.dp))
            readAnalysis.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(k, color = Fox.faint, fontFamily = FoxMono, fontSize = 10.sp, modifier = Modifier.width(88.dp))
                    Text(v, color = if (k.startsWith("NDEF")) Fox.amber else Fox.fg, fontFamily = FoxMono, fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
            }
        } }
    }
}

@Composable
private fun CapLine(name: String, caps: Set<Op>, connected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp))
            .background(if (connected) Fox.live else Fox.faint))
        Spacer(Modifier.width(7.dp))
        Text(name, color = if (connected) Fox.fg else Fox.muted, fontSize = 12.sp, modifier = Modifier.width(88.dp))
        CapBadge("EMU", Op.EMULATE in caps)
        Spacer(Modifier.width(5.dp))
        CapBadge("WRITE", Op.WRITE in caps)
        Spacer(Modifier.width(5.dp))
        CapBadge("READ", Op.READ in caps)
    }
}

@Composable
private fun CapBadge(label: String, on: Boolean) {
    Box(
        Modifier.clip(RoundedCornerShape(5.dp))
            .background(if (on) Fox.live.copy(alpha = 0.16f) else Fox.surface2)
            .border(1.dp, if (on) Fox.live.copy(alpha = 0.5f) else Fox.line, RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(label, color = if (on) Fox.live else Fox.faint, fontFamily = FoxMono, fontSize = 9.sp)
    }
}

private fun String.toBytes(): ByteArray =
    trim().split(Regex("[\\s:]+")).filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()
private fun ByteArray.toHex() = joinToString(" ") { "%02X".format(it) }

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(label, fontSize = 11.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(8.dp))
        .background(if (selected) Fox.violet.copy(alpha = 0.25f) else Fox.surface2)
        .border(1.dp, if (selected) Fox.violet else Fox.line, RoundedCornerShape(8.dp))
        .clickable { onClick() }.padding(horizontal = 11.dp, vertical = 7.dp)) {
        Text(text, color = if (selected) Fox.fg else Fox.muted, fontFamily = FoxMono, fontSize = 11.sp)
    }
}

@Composable
private fun MChipRow(text: String, onClick: () -> Unit) {
    Spacer(Modifier.height(6.dp))
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Fox.surface2).border(1.dp, Fox.line, RoundedCornerShape(8.dp))
        .clickable { onClick() }.padding(horizontal = 11.dp, vertical = 7.dp)) {
        Text(text, color = Fox.muted, fontFamily = FoxMono, fontSize = 11.sp)
    }
}

@Composable
private fun BtnWide(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(11.dp))
        .background(if (enabled) Fox.surface2 else Fox.surface2.copy(alpha = 0.4f))
        .border(1.dp, Fox.line, RoundedCornerShape(11.dp))
        .clickable(enabled = enabled) { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) Fox.fg else Fox.faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RawEditor(kind: String, blocks: List<String>, onRegen: () -> Unit, onEdit: (Int, String) -> Unit) {
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Eyebrow(when (kind) { "block" -> "Blocks (16 bytes)"; "page" -> "Pages (4 bytes)"; "lf" -> "Raw data"; else -> "UID" })
        Spacer(Modifier.weight(1f))
        Text("↻ Regenerate", color = Fox.amber, fontFamily = FoxMono, fontSize = 10.sp, modifier = Modifier.clickable { onRegen() })
    }
    Spacer(Modifier.height(6.dp))
    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        blocks.forEachIndexed { i, v ->
            val tr = kind == "block" && mfcIsTrailer(i)
            val mfg = kind == "block" && i == 0
            val lbl = when (kind) { "block" -> "Blk $i" + (if (mfg) " mfg" else if (tr) " trl" else ""); "page" -> "Pg $i"; else -> "" }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lbl.isNotEmpty()) Text(lbl, color = if (tr || mfg) Fox.amber else Fox.faint, fontFamily = FoxMono, fontSize = 10.sp, modifier = Modifier.width(62.dp))
                RawHexField(v, Modifier.weight(1f)) { onEdit(i, it) }
            }
        }
    }
}

@Composable
private fun RawHexField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FoxMono, fontSize = 11.sp, color = Fox.fg),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier = modifier,
    )
}
