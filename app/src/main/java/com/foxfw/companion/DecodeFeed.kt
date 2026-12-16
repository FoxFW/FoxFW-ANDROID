package com.foxfw.companion

import androidx.compose.runtime.mutableStateListOf
import com.foxfw.companion.ui.Proto
import com.foxfw.companion.ui.protoFiat
import com.foxfw.companion.ui.protoKeeloq
import com.foxfw.companion.ui.protoRolling
import com.foxfw.companion.ui.protoFixed
import com.foxfw.companion.ui.protoSensor
import com.foxfw.companion.ui.protoRf
import com.foxfw.companion.ui.protoReplay
import com.foxfw.companion.ui.protoKia
import com.foxfw.companion.ui.protoPandora
import com.foxfw.companion.ui.protoPsa
import com.foxfw.companion.ui.protoVag

/** Live decode results captured from the Flipper CC1101, shared across Device + Decode screens. */
object DecodeFeed {
    data class Item(
        val proto: Proto, val title: String, val meta: String, val bars: Int, val tMs: Long,
        val frame: FobEngine.Frame, val subText: String,
    )

    val items = mutableStateListOf<Item>()
    var decodedToday = 0; private set

    /** subText = the raw .sub the frames were decoded from (kept for the fob's replay/forge). */
    fun add(frames: List<FobEngine.Frame>, subText: String = "") {
        for (f in frames) {
            val item = toItem(f, subText)
            items.add(0, item)
            HistoryStore.log("decode", item.title, item.meta, subText, "sub")
            CaptureAlerts.onCapture(FoxApplication.instance, item.title, item.meta, item.tMs)
        }
        decodedToday += frames.size
        while (items.size > 30) items.removeAt(items.size - 1)
    }

    /** Surface a capture the Flipper firmware decoded but the native decoder doesn't model (generic fixed-code
     *  remotes — Princeton, CAME, Nice, Holtek, etc.). Pulls Protocol + Key straight from the .sub
     *  so it still lands in the feed and fires a notification, same as a natively-decoded hit. */
    fun addRaw(subText: String) {
        val proto = Regex("Protocol:\\s*(.+)").find(subText)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("RAW", true) } ?: "Sub-GHz"
        val key = Regex("Key:\\s*(.+)").find(subText)?.groupValues?.get(1)?.trim()
            ?.replace(" ", "")?.takeIf { it.isNotEmpty() && it.any { c -> c != '0' } }
        val f = FobEngine.Frame(
            make = proto, serialHex = key, cnt = null, btn = null, btnName = null,
            next = null, nextCnt = null, crcOk = null, gate = null,
            kind = if (NativeDecode.loaded) NativeDecode.kindOf(proto).ifBlank { null } else null,
            cracked = crackedFromSub(subText),
        )
        val item = toItem(f, subText)
        items.add(0, item)
        HistoryStore.log("decode", item.title, item.meta, subText, "sub")
        CaptureAlerts.onCapture(FoxApplication.instance, item.title, item.meta, item.tMs)
        decodedToday += 1
        while (items.size > 30) items.removeAt(items.size - 1)
    }

    /** Build an Item (for the fob screen) from a frame + its .sub — e.g. opening a saved capture. */
    fun makeItem(f: FobEngine.Frame, subText: String): Item = toItem(f, subText)

    private fun toItem(f: FobEngine.Frame, subText: String): Item {
        val parts = buildList {
            f.serialHex?.let { add("serial 0x$it") }
            f.btnName?.let { add(it) } ?: f.btn?.let { add("btn $it") }
            f.cnt?.let { add("cnt 0x%X".format(it)) }
            f.gate?.let { add(it) }
        }
        val title = f.make + (if (f.gate != null) " · gate" else "")
        return Item(pillFor(f), title, parts.joinToString(" · ").ifEmpty { "decoded" },
            if (f.crcOk == true) 4 else 2, System.currentTimeMillis(), f, subText)
    }

    private fun proto(make: String): Proto {
        val m = make.uppercase()
        return when {
            "VAG" in m || "VW" in m || "AUDI" in m || "SKODA" in m || "SEAT" in m -> protoVag
            "PSA" in m || "PEUGEOT" in m || "CITRO" in m || "OPEL" in m -> protoPsa
            "FIAT" in m || "DUCATO" in m -> protoFiat
            "KIA" in m || "HYUNDAI" in m -> protoKia
            "PANDORA" in m || "DXL" in m || "SCHER" in m || "SHERIFF" in m -> protoPandora
            else -> protoKeeloq
        }
    }

    private fun pillFor(f: FobEngine.Frame): Proto {
        return when (f.kind) {
            "fixed" -> protoFixed
            "sensor" -> protoSensor
            // ROLLING only when the rolling secret was actually recovered (KeeLoq manufacturer key,
            // Fiat/Hitag2 key) -> can forge the next code. Otherwise replay-only. A plaintext counter
            // (e.g. Fiat's control field) is NOT a crack, so it no longer drives this.
            "rolling" -> if (f.cracked == true) protoRolling else protoReplay
            else -> protoRf
        }
    }

    /** True iff a saved .sub shows the rolling secret was recovered: a real Manufacture name
     *  (KeeLoq decrypt) or a Hitag2 Key field (Fiat family). Mirrors the native `cracked` signal
     *  for the Flipper-decoded path, which doesn't re-run the native decoder. */
    private fun crackedFromSub(subText: String): Boolean {
        val mf = Regex("(?m)^Manufacture:\\s*(.+)$").find(subText)?.groupValues?.get(1)?.trim()
        val mfReal = mf != null && mf.isNotEmpty() && !mf.equals("Unknown", true) && mf != "0"
        val hasHitag2Key = Regex("(?m)^Hitag2 Key:").containsMatchIn(subText)
        return mfReal || hasHitag2Key
    }
}

/** "now / 12s / 3m" relative label. */
fun agoLabel(tMs: Long): String {
    val s = ((System.currentTimeMillis() - tMs) / 1000).toInt()
    return when {
        s < 3 -> "now"
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m"
        else -> "${s / 3600}h"
    }
}
