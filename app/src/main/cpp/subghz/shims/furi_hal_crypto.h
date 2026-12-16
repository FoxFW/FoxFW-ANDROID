/* Minimal furi_hal_crypto shim for native crypto-protocol decode (beninca_arc).
   AES-128 ECB single-block encrypt, backed by fox_aes (FIPS-197 validated). */
#pragma once
#include <stdint.h>
#include <stdbool.h>
#include "fox_aes.h"

static inline bool furi_hal_crypto_aes128_ecb_encrypt(const uint8_t* key, const uint8_t* input, uint8_t* output){
    fox_aes128_ecb_encrypt(key, input, output); return true;
}
static inline bool furi_hal_crypto_aes128_ecb_decrypt(const uint8_t* key, const uint8_t* input, uint8_t* output){
    fox_aes128_ecb_decrypt(key, input, output); return true;
}
