/* Minimal mbedtls AES-128 ECB shim for native crypto-protocol decode (kia_v6).
   Backed by fox_aes (standard AES-128, FIPS-197 validated). Only the subset the
   Flipper protocols use: init/free, setkey_enc/dec, crypt_ecb. Key expansion is
   done per crypt call inside fox_aes, so the context just holds the key. */
#pragma once
#include <stdint.h>
#include <string.h>
#include "fox_aes.h"

#define MBEDTLS_AES_ENCRYPT 1
#define MBEDTLS_AES_DECRYPT 0

typedef struct { uint8_t key[16]; } mbedtls_aes_context;

static inline void mbedtls_aes_init(mbedtls_aes_context* ctx){ memset(ctx, 0, sizeof(*ctx)); }
static inline void mbedtls_aes_free(mbedtls_aes_context* ctx){ if(ctx) memset(ctx, 0, sizeof(*ctx)); }
static inline int mbedtls_aes_setkey_enc(mbedtls_aes_context* ctx, const uint8_t* key, unsigned int keybits){
    (void)keybits; memcpy(ctx->key, key, 16); return 0; }
static inline int mbedtls_aes_setkey_dec(mbedtls_aes_context* ctx, const uint8_t* key, unsigned int keybits){
    (void)keybits; memcpy(ctx->key, key, 16); return 0; }
static inline int mbedtls_aes_crypt_ecb(mbedtls_aes_context* ctx, int mode,
                                        const uint8_t input[16], uint8_t output[16]){
    if(mode == MBEDTLS_AES_DECRYPT) fox_aes128_ecb_decrypt(ctx->key, input, output);
    else                            fox_aes128_ecb_encrypt(ctx->key, input, output);
    return 0;
}
