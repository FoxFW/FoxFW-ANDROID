// FM11RF08/08S static-encrypted-nonce reused-key recovery for FoxDen.
//
// Recovers 48-bit MIFARE Classic sector keys from "static encrypted nonce" captures taken
// through the Fudan FM11RF08S factory backdoor (the attack published by Philippe Teuwen /
// Quarkslab, eprint 2024/1275, and implemented in Proxmark3 Iceman). The Flipper collects,
// per sector and key type, the fixed tag nonce nt, its backdoor-observed encrypted form
// nt_enc, and the 4 nonce parity-error bits; this solver runs offline on the desktop.
//
// A key that is reused across several sectors (the common case on these cards) is recovered
// by generating each sector's Crypto1 candidate-state list from its (nt, nt_enc, par_err)
// and intersecting: a key present in >= threshold sectors' lists is the real key.
//
// PC-only (the FoxDen compute host): each sector transiently allocates ~18 MB. Never run on
// the Flipper.
//
// Crypto1 core: crapto1 by bla <blapost@gmail.com> (GPLv2+). Attack and nonce model:
// Philippe Teuwen / Quarkslab; Proxmark3 Iceman (Doegox). See the .cpp header for full
// attribution. This file carries forward their GPL licensing.
#ifndef ONYX_SIGNAL_FM11RF08S_H
#define ONYX_SIGNAL_FM11RF08S_H

#include <cstdint>

namespace onyx {

struct Fm11Nonce {
    uint32_t nt;      // static (fixed) tag nonce, plaintext, for this sector+keytype
    uint32_t nt_enc;  // static ENCRYPTED nonce observed via the backdoor nested auth
    uint8_t  par_err; // 4 nonce parity-error bits; bit i corresponds to byte i of nt_enc
};

// Recover keys shared across sectors. All captures are for ONE card UID and ONE key type.
//   uid       : card UID (4 bytes, big-endian as the Crypto1 cipher consumes it)
//   nonces    : one capture per sector (nonces[i] = sector i); sectors with no capture
//               should have nt == 0 && nt_enc == 0 and are skipped
//   count     : number of entries in nonces
//   threshold : minimum number of sectors a key must appear in (3 = validated default)
//   out_keys  : receives the distinct recovered 48-bit keys
//   max_out   : capacity of out_keys
// Returns the number of keys written (0 if none / bad captures).
int fm11rf08s_recover(uint32_t uid, const Fm11Nonce* nonces, int count,
                      int threshold, uint64_t* out_keys, int max_out);

// Built-in self-test: synthesizes 3 sectors sharing a known key (no hardware needed) and
// verifies the solver recovers exactly that key. Returns true on success.
bool fm11rf08s_selftest();

} // namespace onyx

#endif // ONYX_SIGNAL_FM11RF08S_H
