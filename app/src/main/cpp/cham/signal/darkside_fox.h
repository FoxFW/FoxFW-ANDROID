// MIFARE Classic "darkside" (common-prefix) Crypto1 key recovery for FoxDen.
//
// Recovers candidate 48-bit sector keys from ONE darkside capture collected by the Flipper
// (the attack that needs no known key and no reader - it exploits the card's encrypted-NACK
// parity leak). Inputs are the standard darkside tuple:
//   uid       - card UID (4 bytes, big-endian as the Crypto1 cipher consumes it)
//   nt        - the (fixed) tag nonce the capture was taken against
//   nr        - the reader-nonce prefix (low 5 bits are varied during collection)
//   par_info  - 8 packed parity bytes (one per varied low-bit value)
//   ks_info   - 8 packed keystream nibbles (ks3, the bits that encrypt the 4-bit NACK)
// Fills out[] with up to max distinct candidate keys and returns the count (0 = bad/short
// capture). One capture usually yields several candidates; they are disambiguated by a
// second round or verified on the card. PC-only: transiently allocates ~24 MB (this is the
// compute-host crack, never run on the Flipper).
#ifndef ONYX_SIGNAL_DARKSIDE_FOX_H
#define ONYX_SIGNAL_DARKSIDE_FOX_H

#include <cstdint>

namespace onyx {

int darkside_recover_fox(uint32_t uid, uint32_t nt, uint32_t nr,
                     uint64_t par_info, uint64_t ks_info,
                     uint64_t* out, int max);

} // namespace onyx

#endif // ONYX_SIGNAL_DARKSIDE_FOX_H
