/* Compact AES-128 ECB (encrypt + decrypt) for native crypto-protocol decode on the phone.
   Backs the mbedtls/aes.h shim (kia_v6) and furi_hal_crypto.h shim (beninca_arc).
   Standard Rijndael; validated bit-identical against FIPS-197 known-answer vectors. */
#pragma once
#include <stdint.h>
void fox_aes128_ecb_encrypt(const uint8_t key[16], const uint8_t in[16], uint8_t out[16]);
void fox_aes128_ecb_decrypt(const uint8_t key[16], const uint8_t in[16], uint8_t out[16]);
