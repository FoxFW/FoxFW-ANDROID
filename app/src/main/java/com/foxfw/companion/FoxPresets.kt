package com.foxfw.companion

/**
 * SubGHz modulation presets, hardcoded from the Flipper firmware's setting_user.txt (#258). The 4
 * standard presets apply via their companion-FAP index (0=AM270, 1=AM650, 2=FM238, 3=FM476); every
 * custom preset applies by writing its CC1101 register blob to the FAP's preset.bin and using index
 * [FlipperRf.CUSTOM] (5). Register layout = subghz "Custom_preset_data": reg/val pairs, 00 00
 * terminator, then the 8-byte PA table. No transport from the Flipper needed — the data lives here.
 */
data class FoxPreset(val label: String, val idx: Int, private val hex: String? = null) {
    /** Parsed CC1101 register blob for a custom preset, or null for a standard (index-only) preset. */
    val custom: ByteArray? by lazy(LazyThreadSafetyMode.NONE) {
        hex?.split(' ')?.filter { it.isNotBlank() }?.map { it.toInt(16).toByte() }?.toByteArray()
    }
}

object FoxPresets {
    val ALL: List<FoxPreset> = listOf(
        FoxPreset("AM650", 1),
        FoxPreset("AM270", 0),
        FoxPreset("FM238", 2),
        FoxPreset("FM476", 3),
        FoxPreset("OOK_LR", 5, "02 0D 07 04 08 32 0B 06 10 F8 11 32 12 30 14 00 15 00 18 18 19 16 1B 07 1C 00 1D B1 20 FB 21 B6 22 11 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("OOK_U", 5, "02 0D 07 04 08 32 0B 06 10 F8 11 32 12 30 14 00 15 00 17 0C 18 18 19 16 1B 07 1C 00 1D B1 20 FB 21 B6 22 11 2C 81 2D 35 2E 09 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("AM_1", 5, "02 0D 07 04 08 32 0B 06 10 C9 11 F8 12 30 14 00 15 14 18 18 19 16 1B 07 1C 00 1D 91 20 FB 21 55 22 00 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("FSK_1", 5, "02 0D 03 47 08 32 0B 0C 10 C7 11 93 12 00 13 22 14 F8 15 35 18 18 19 1D 1B 04 1C 00 1D 92 20 FB 21 B6 22 17 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FM80", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 04 11 83 10 67 15 55 18 18 19 16 1D 91 1C 00 1B 07 20 FB 22 10 21 56 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("FM95", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 04 11 83 10 67 15 24 18 18 19 16 1D 91 1C 00 1B 07 20 FB 22 10 21 56 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("FM15k", 5, "02 0D 03 47 08 32 0B 06 10 A7 11 32 12 00 13 00 14 00 15 32 18 18 19 1D 1B 04 1C 00 1D 92 20 FB 21 B6 22 17 00 00 00 12 0E 34 60 C5 C1 C0"),
        FoxPreset("FreqFast", 5, "02 0D 03 47 08 32 0B 0C 15 35 14 F8 13 22 12 00 11 93 10 C8 18 18 19 1D 1D 92 1C 00 1B 04 20 FB 22 17 21 B6 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FreqUnlckd", 5, "02 0D 03 47 08 32 0B 06 0C 00 0D 10 0E B0 0F 71 10 CC 11 90 12 80 13 22 14 F8 15 50 16 07 17 30 18 18 19 1D 1A 1C 1B 43 1C 40 1D 91 20 FB 21 B6 22 11 23 E9 24 2A 25 00 26 1F 2C 81 2D 35 2E 09 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("Pagers", 5, "02 0D 07 04 08 32 0B 06 10 64 11 93 12 0C 13 02 14 00 15 15 18 18 19 16 1B 07 1C 00 1D 91 20 FB 21 56 22 10 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("FORDv1", 5, "02 0D 03 47 08 32 0B 0C 15 35 14 F8 13 22 12 00 11 93 10 C7 18 18 19 1D 1D 92 1C 00 1B 04 20 FB 22 17 21 B6 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FORDv2", 5, "02 0D 03 47 08 32 0B 0C 15 34 14 F8 13 22 12 00 11 93 10 69 18 18 19 1D 1D 92 1C 00 1B 04 20 FB 22 17 21 B6 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FORDv3", 5, "02 0D 03 47 08 32 0B 06 0C 00 0D 10 0E B0 0F 71 10 CA 11 83 12 80 13 22 14 F8 15 42 16 07 17 30 18 18 19 1D 1A 1C 1B 43 1C 40 1D 91 20 FB 21 B6 22 00 23 E9 24 2A 25 00 26 1F 2C 81 2D 35 2E 09 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FORDv3-Orig", 5, "02 0D 03 47 08 32 0B 06 0C 00 0D 10 0D 0D 10 C5 11 83 12 80 13 22 14 F8 15 42 16 07 17 30 18 18 19 1D 1A 1C 1B 43 1C 40 1D 91 20 FB 21 B6 22 00 23 E9 24 2A 25 00 26 1F 2C 81 2D 35 2E 09 00 00 12 0E 1D 34 60 84 C8 C0"),
        FoxPreset("FORDv4", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 04 11 83 10 6A 15 31 18 18 19 16 1D 91 1C 00 1B 07 20 FB 22 10 21 56 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("FORDv5", 5, "00 0D 01 2E 02 0D 03 47 08 32 0B 06 0C 00 0D 10 0E B0 0F 71 10 CA 11 83 12 80 15 42 18 18 19 1D 1A 1C 1B 43 1C 40 1D 91 20 FB 21 B6 23 E9 24 2A 25 00 26 1F 2C 81 2D 35 2E 09 00 00 50 00 00 00 00 00 00 00"),
        FoxPreset("FORDv6", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 04 11 30 10 B0 15 15 18 18 19 16 1D 91 1C 00 1B 07 20 43 22 10 21 50 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("AUDIv1", 5, "02 0D 0B 06 08 32 07 04 14 00 13 00 12 30 11 32 10 17 18 18 19 18 1D 91 1C 00 1B 07 20 FB 22 11 21 B6 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("AUDIv2", 5, "02 0D 03 07 08 32 0B 06 14 00 13 00 12 30 11 32 10 17 18 18 18 18 19 91 1C 00 1B 07 20 FB 22 11 21 B6 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("AUDIv3", 5, "02 0D 03 47 08 32 0B 06 0C 00 0D 10 0E B0 0F 71 10 17 11 32 12 30 13 22 14 F8 15 15 16 07 17 30 18 18 19 1D 1A 1C 1B 43 1C 40 1D 91 20 1D 21 B6 22 11 23 E9 24 2A 25 00 26 1F 2C 81 2D 35 2E 09 00 00 00 C0 00 00 00 00 00 00"),
        FoxPreset("Honda1", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 04 11 36 10 69 15 32 18 18 19 16 1D 91 1C 00 1B 07 20 FB 22 10 21 56 00 00 C0 00 00 00 00 00 00 00"),
        FoxPreset("Honda2", 5, "02 0D 0B 06 08 32 07 04 14 00 13 02 12 07 11 36 10 E9 15 32 18 18 19 16 1D 92 1C 40 1B 03 20 FB 22 10 21 56 00 00 C0 00 00 00 00 00 00 00"),
    )
    val LABELS: List<String> = ALL.map { it.label }
    fun byLabel(label: String): FoxPreset = ALL.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: ALL[0]
    fun indexOfLabel(label: String): Int = ALL.indexOfFirst { it.label.equals(label, ignoreCase = true) }.coerceAtLeast(0)
    fun byPos(pos: Int): FoxPreset = ALL.getOrElse(pos) { ALL[0] }
}
