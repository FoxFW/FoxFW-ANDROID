#include <furi.h>
#include <lib/subghz/environment.h>
#include <lib/subghz/subghz_keystore.h>
#include <lib/subghz/subghz_keystore_i.h>
#include <lib/subghz/protocols/keeloq_common.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <stdint.h>
/* #101 harness: a REAL SubGhzKeystore (data array + mfname + kl_type) so the
 * crypto garage protocols' check_remote_controller can touch keystore fields
 * without crashing. A test manufacturer key can be injected via env vars so
 * those protocols actually re-derive on TX (the behaviour the TxRaw raw-replay
 * guard must suppress). Empty by default -> no key -> verbatim passthrough. */
static struct SubGhzKeystore g_ks;
static int g_init;
int32_t furi_hal_subghz_get_rolling_counter_mult(void) { return 1; }
extern const unsigned char fx_ks_blob[];
extern const unsigned int fx_ks_blob_len;
extern const unsigned long long fx_ks_seed;
/* De-obfuscate the embedded manufacturer keystore (299 keys) and populate g_ks. */
static void fx_ks_populate(struct SubGhzKeystore* ks) {
    unsigned int n = fx_ks_blob_len; if(n < 2) return;
    unsigned char* b = malloc(n); if(!b) return;
    uint64_t s = fx_ks_seed;
    for(unsigned int i = 0; i < n; i++) { s ^= s << 13; s ^= s >> 7; s ^= s << 17; b[i] = fx_ks_blob[i] ^ (unsigned char)(s & 0xFF); }
    unsigned int off = 2; uint16_t cnt = (uint16_t)(b[0] | (b[1] << 8));
    for(uint16_t r = 0; r < cnt && off + 11 <= n; r++) {
        uint64_t key = 0; for(int j = 0; j < 8; j++) key |= ((uint64_t)b[off + j]) << (8 * j);
        uint16_t typ = (uint16_t)(b[off + 8] | (b[off + 9] << 8));
        uint8_t nl = b[off + 10]; off += 11;
        if((unsigned int)(off + nl) > n) break;
        char nm[256]; memcpy(nm, b + off, nl); nm[nl] = 0; off += nl;
        SubGhzKey item; item.name = furi_string_alloc_set_str(nm); item.key = key; item.type = typ;
        SubGhzKeyArray_push_back(ks->data, item);
    }
    free(b);
}
static void keystore_ensure(void) {
    if(g_init) return;
    SubGhzKeyArray_init(g_ks.data);
    g_ks.mfname = "";
    g_ks.kl_type = 0;
    g_init = 1;
    fx_ks_populate(&g_ks);
    const char* ek = getenv("HARNESS_MFKEY");
    if(ek && *ek) {
        uint64_t k = strtoull(ek, NULL, 16);
        const char* nm = getenv("HARNESS_MFNAME"); if(!nm) nm = "TestMf";
        uint16_t ty = KEELOQ_LEARNING_NORMAL;
        if(getenv("HARNESS_MFTYPE")) ty = (uint16_t)atoi(getenv("HARNESS_MFTYPE"));
        if(getenv("HARNESS_KLTYPE")) g_ks.kl_type = (uint8_t)atoi(getenv("HARNESS_KLTYPE"));
        SubGhzKey item; item.name = furi_string_alloc(); furi_string_set(item.name, nm);
        item.key = k; item.type = ty;
        SubGhzKeyArray_push_back(g_ks.data, item);
    }
}
SubGhzKeystore* subghz_environment_get_keystore(SubGhzEnvironment* e) { (void)e; keystore_ensure(); return &g_ks; }
/* Clear the per-decode keystore manufacturer state. The keystore (g_ks) is a shared
 * global, so a forge that recovers a manufacturer leaves mfname/kl_type set; reset them
 * before each decode so cracking starts from a clean slate (firmware resets this per load). */
void fx_ks_reset_mf(void) { keystore_ensure(); g_ks.mfname = ""; g_ks.kl_type = 0; }
SubGhzKeyArray_t* subghz_keystore_get_data(SubGhzKeystore* k) { keystore_ensure(); return &g_ks.data; }
void subghz_keystore_reset_kl(SubGhzKeystore* k) { (void)k; }
bool subghz_keystore_raw_get_data(const char* f, size_t o, uint8_t* d, size_t l) {
    if(!f || !d) return false;
    static const uint8_t FOX_NICE_FLOR_S_TBL[32] = {
        0x19,0x05,0x3F,0x61,0xCB,0x6D,0x45,0x0A,0x03,0x07,0x40,0x05,0x47,0x86,0xB4,0x4A,
        0x29,0x9E,0x66,0xC7,0x5D,0x76,0xAF,0x65,0x3C,0x4D,0x8F,0xAE,0x67,0x94,0x1D,0x55};
    static const uint8_t FOX_ALUTECH_AT_4N_TBL[32] = {
        0xC6,0xEF,0x37,0x20,0xAC,0x54,0x0F,0x39,0x65,0x9D,0x1F,0x68,0x61,0xC8,0x86,0x47,
        0xB7,0xFA,0xE4,0x32,0x76,0xB9,0xDA,0xF5,0x9E,0x37,0x79,0xB9,0x00,0x00,0x00,0x00};
    const uint8_t* tbl = NULL;
    if(!strcmp(f, "nice_flor_s")) tbl = FOX_NICE_FLOR_S_TBL;
    else if(!strcmp(f, "alutech_at_4n")) tbl = FOX_ALUTECH_AT_4N_TBL;
    if(!tbl) return false;
    if(o > 32 || l > (size_t)(32 - o)) return false;
    memcpy(d, tbl + o, l);
    return true;
}
