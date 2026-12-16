package com.foxfw.companion

/**
 * Outcome of a Flipper radio op, derived from the FAP's io_status.txt (Task F2) plus
 * whether the FAP launched at all. `ok` = the op actually succeeded. `label` is a short UI string.
 */
sealed class TxResult(val ok: Boolean, val label: String) {
    object Ok : TxResult(true, "sent")
    object RadioFail : TxResult(false, "radio op failed")
    object NoDevice : TxResult(false, "no CC1101 found")
    object BadArgs : TxResult(false, "bad args")
    object NotConnected : TxResult(false, "Flipper not connected")
    object Launched : TxResult(true, "launched (no status)")
    // appStart reported OK but the FAP never wrote io_status -> it did not actually run (loader
    // false-succeeded, or a resident FAP — e.g. a leaked live sweep — was holding the loader).
    // The radio was NOT keyed, so this is a FAILURE: say so instead of claiming a transmit.
    object NotTransmitted : TxResult(false, "didn't transmit — close any app on the Flipper (hold Back) & retry")
    // FAP fox_do_tx distinct failure codes (fox_ch_subghz.c): -4 the file-encoder worker wouldn't start
    // (the .sub probably isn't a RAW pulse-train capture); -5 the async TX never completed within the
    // FAP's 8s cap (radio stalled / contention) — the FAP now bails + reports instead of hanging to the
    // 20s watchdog crash.
    object EncoderFail : TxResult(false, "TX encoder couldn't start — this .sub may not be a RAW capture")
    object TxStalled : TxResult(false, "radio didn't finish the send (stalled) — try USB, or reconnect BLE")
    object SavedForProtoPirate : TxResult(true, "saved — transmit via ProtoPirate")
}

/** Pure map of (did appStart launch?, io_status.txt content) -> TxResult.
 *  The FAP writes the channel's numeric return code ("0" = success, negative = failure); older/other
 *  builds may write word tokens — accept both so a good TX isn't mislabelled "bad args". */
fun txResultFromStatus(launchedOk: Boolean, status: String?): TxResult = when {
    !launchedOk -> TxResult.NotConnected
    status == null -> TxResult.NotTransmitted
    else -> when (status.trim()) {
        "ok", "0" -> TxResult.Ok
        "radio-fail", "-2" -> TxResult.RadioFail
        "no-device", "-3" -> TxResult.NoDevice
        "bad-args", "-1" -> TxResult.BadArgs
        "-4" -> TxResult.EncoderFail
        "-5" -> TxResult.TxStalled
        else -> TxResult.BadArgs
    }
}
