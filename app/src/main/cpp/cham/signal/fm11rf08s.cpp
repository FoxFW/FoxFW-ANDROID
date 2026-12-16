// FM11RF08/08S static-encrypted-nonce reused-key recovery for FoxDen.  See fm11rf08s.h.
//
// ATTRIBUTION / LICENSE (GPLv2+)
//   Crypto1 cipher and lfsr_recovery32 state-recovery: "crapto1" by bla <blapost@gmail.com>,
//     Copyright (C) 2008-2009.  (The recursive quicksort in bla's original is replaced here
//     by the C standard-library qsort to bound recursion depth; the algorithm is unchanged.)
//   FM11RF08S static-encrypted-nonce backdoor attack and the per-sector nonce/parity model:
//     Philippe Teuwen / Quarkslab ("Recovering keys from a backdoored FM11RF08S", IACR
//     eprint 2024/1275) and the Proxmark3 Iceman implementation (Doegox and contributors,
//     tools/mfc/card_only/staticnested_1nt.c).  This solver is a clean-room C++ port of that
//     public, open-source method into FoxDen.
//
// Everything that is not the public entry points lives in an anonymous namespace (internal
// linkage) so that the Crypto1 primitives here never clash at link time with the copies
// bundled by darkside.cpp / mfkey32_lowmem.cpp.  Portable C++ only: no pthreads, no
// __attribute__((constructor)), no GNU extensions -- builds under MSVC and MinGW alike.
#include "fm11rf08s.h"

#include <cstdint>
#include <cstdlib>
#include <vector>
#include <algorithm>

namespace onyx {
namespace {

// ------------------------------------------------------------------ crapto1 (bla, GPLv2+)
struct Crypto1State { uint32_t odd, even; };

#define BIT(x, n)   ((x) >> (n) & 1)
#define BEBIT(x, n) BIT(x, (n) ^ 24)
static const uint32_t LF_POLY_ODD  = 0x29CE5CU;
static const uint32_t LF_POLY_EVEN = 0x870804U;

static inline int parity(uint32_t x) {
    x ^= x >> 16;
    x ^= x >> 8;
    x ^= x >> 4;
    return BIT(0x6996, x & 0xf);
}
static inline int filter(uint32_t const x) {
    uint32_t f;
    f  = 0xf22c0 >> (x       & 0xf) & 16;
    f |= 0x6c9c0 >> (x >>  4 & 0xf) &  8;
    f |= 0x3c8b0 >> (x >>  8 & 0xf) &  4;
    f |= 0x1e458 >> (x >> 12 & 0xf) &  2;
    f |= 0x0d938 >> (x >> 16 & 0xf) &  1;
    return BIT(0xEC57E80A, f);
}

static void crypto1_init(Crypto1State* s, uint64_t key) {
    s->odd = s->even = 0;
    for (int i = 47; i > 0; i -= 2) {
        s->odd  = s->odd  << 1 | (uint32_t)BIT(key, (i - 1) ^ 7);
        s->even = s->even << 1 | (uint32_t)BIT(key, i ^ 7);
    }
}
static void crypto1_get_lfsr(const Crypto1State* state, uint64_t* lfsr) {
    *lfsr = 0;
    for (int i = 23; i >= 0; --i) {
        *lfsr = *lfsr << 1 | (uint64_t)BIT(state->odd,  i ^ 3);
        *lfsr = *lfsr << 1 | (uint64_t)BIT(state->even, i ^ 3);
    }
}
static uint8_t crypto1_bit(Crypto1State* s, uint8_t in, int is_encrypted) {
    uint32_t feedin;
    uint8_t ret = (uint8_t)filter(s->odd);
    feedin  = (uint32_t)(ret & !!is_encrypted);
    feedin ^= (uint32_t)!!in;
    feedin ^= LF_POLY_ODD  & s->odd;
    feedin ^= LF_POLY_EVEN & s->even;
    s->even = s->even << 1 | (uint32_t)parity(feedin);
    uint32_t x = s->odd; s->odd = s->even; s->even = x;
    return ret;
}
static uint32_t crypto1_word(Crypto1State* s, uint32_t in, int is_encrypted) {
    uint32_t ret = 0;
    for (uint32_t i = 0; i < 32; ++i)
        ret |= (uint32_t)crypto1_bit(s, (uint8_t)BEBIT(in, i), is_encrypted) << (i ^ 24);
    return ret;
}
static uint8_t lfsr_rollback_bit(Crypto1State* s, uint32_t in, int fb) {
    int out;
    uint8_t ret;
    s->odd &= 0xffffff;
    uint32_t x = s->odd; s->odd = s->even; s->even = x;
    out  = (int)(s->even & 1);
    out ^= (int)(LF_POLY_EVEN & (s->even >>= 1));
    out ^= (int)(LF_POLY_ODD & s->odd);
    out ^= (int)!!in;
    out ^= (ret = (uint8_t)filter(s->odd)) & !!fb;
    s->even |= (uint32_t)parity((uint32_t)out) << 23;
    return ret;
}
static uint32_t lfsr_rollback_word(Crypto1State* s, uint32_t in, int fb) {
    uint32_t ret = 0;
    for (int i = 31; i >= 0; --i)
        ret |= (uint32_t)lfsr_rollback_bit(s, (uint32_t)BEBIT(in, i), fb) << (i ^ 24);
    return ret;
}

static int cmp_u32(const void* a, const void* b) {
    uint32_t x = *(const uint32_t*)a, y = *(const uint32_t*)b;
    return (x > y) - (x < y);
}
static void sort_u32(uint32_t* const start, uint32_t* const stop) {
    if (stop > start)
        qsort(start, (size_t)(stop - start + 1), sizeof(uint32_t), cmp_u32);
}
static inline uint32_t* binsearch(uint32_t* start, uint32_t* stop) {
    uint32_t mid, val = *stop & 0xff000000;
    while (start != stop) {
        if (start[mid = (uint32_t)((stop - start) >> 1)] > val) stop = &start[mid];
        else start += mid + 1;
    }
    return start;
}
static inline void update_contribution(uint32_t* item, const uint32_t mask1, const uint32_t mask2) {
    uint32_t p = *item >> 25;
    p = p << 1 | (uint32_t)parity(*item & mask1);
    p = p << 1 | (uint32_t)parity(*item & mask2);
    *item = p << 24 | (*item & 0xffffff);
}
static inline void extend_table(uint32_t* tbl, uint32_t** end, int bit, int m1, int m2, uint32_t in) {
    in <<= 24;
    for (*tbl <<= 1; tbl <= *end; *++tbl <<= 1)
        if (filter(*tbl) ^ filter(*tbl | 1)) {
            *tbl |= (uint32_t)(filter(*tbl) ^ bit);
            update_contribution(tbl, (uint32_t)m1, (uint32_t)m2);
            *tbl ^= in;
        } else if (filter(*tbl) == bit) {
            *++*end = tbl[1];
            tbl[1] = tbl[0] | 1;
            update_contribution(tbl, (uint32_t)m1, (uint32_t)m2);
            *tbl++ ^= in;
            update_contribution(tbl, (uint32_t)m1, (uint32_t)m2);
            *tbl ^= in;
        } else
            *tbl-- = *(*end)--;
}
static inline void extend_table_simple(uint32_t* tbl, uint32_t** end, int bit) {
    for (*tbl <<= 1; tbl <= *end; *++tbl <<= 1)
        if (filter(*tbl) ^ filter(*tbl | 1)) {
            *tbl |= (uint32_t)(filter(*tbl) ^ bit);
        } else if (filter(*tbl) == bit) {
            *++*end = *++tbl;
            *tbl = tbl[-1] | 1;
        } else
            *tbl-- = *(*end)--;
}
static Crypto1State* recover(uint32_t* o_head, uint32_t* o_tail, uint32_t oks,
                             uint32_t* e_head, uint32_t* e_tail, uint32_t eks, int rem,
                             Crypto1State* sl, uint32_t in) {
    uint32_t *o, *e, i;
    if (rem == -1) {
        for (e = e_head; e <= e_tail; ++e) {
            *e = *e << 1 ^ (uint32_t)parity(*e & LF_POLY_EVEN) ^ (uint32_t)!!(in & 4);
            for (o = o_head; o <= o_tail; ++o, ++sl) {
                sl->even = *o;
                sl->odd = *e ^ (uint32_t)parity(*o & LF_POLY_ODD);
                sl[1].odd = sl[1].even = 0;
            }
        }
        return sl;
    }
    for (i = 0; i < 4 && rem--; i++) {
        extend_table(o_head, &o_tail, (int)((oks >>= 1) & 1),
                     (int)(LF_POLY_EVEN << 1 | 1), (int)(LF_POLY_ODD << 1), 0);
        if (o_head > o_tail) return sl;
        extend_table(e_head, &e_tail, (int)((eks >>= 1) & 1),
                     (int)LF_POLY_ODD, (int)(LF_POLY_EVEN << 1 | 1), (in >>= 2) & 3);
        if (e_head > e_tail) return sl;
    }
    sort_u32(o_head, o_tail);
    sort_u32(e_head, e_tail);
    while (o_tail >= o_head && e_tail >= e_head)
        if (((*o_tail ^ *e_tail) >> 24) == 0) {
            o_tail = binsearch(o_head, o = o_tail);
            e_tail = binsearch(e_head, e = e_tail);
            sl = recover(o_tail--, o, oks, e_tail--, e, eks, rem, sl, in);
        } else if (*o_tail > *e_tail)
            o_tail = binsearch(o_head, o_tail) - 1;
        else
            e_tail = binsearch(e_head, e_tail) - 1;
    return sl;
}
static Crypto1State* lfsr_recovery32(uint32_t ks2, uint32_t in) {
    Crypto1State* statelist;
    uint32_t *odd_head = 0, *odd_tail = 0, oks = 0;
    uint32_t *even_head = 0, *even_tail = 0, eks = 0;
    int i;
    for (i = 31; i >= 0; i -= 2) oks = oks << 1 | (uint32_t)BEBIT(ks2, i);
    for (i = 30; i >= 0; i -= 2) eks = eks << 1 | (uint32_t)BEBIT(ks2, i);
    odd_head  = odd_tail  = (uint32_t*)malloc((size_t)sizeof(uint32_t) << 21);
    even_head = even_tail = (uint32_t*)malloc((size_t)sizeof(uint32_t) << 21);
    statelist = (Crypto1State*)malloc((size_t)sizeof(Crypto1State) << 18);
    if (!odd_head || !even_head || !statelist) { free(odd_head); free(even_head); free(statelist); return 0; }
    --odd_tail; --even_tail;
    statelist->odd = statelist->even = 0;
    for (i = 1 << 20; i >= 0; --i) {
        if (filter((uint32_t)i) == (int)(oks & 1)) *++odd_tail  = (uint32_t)i;
        if (filter((uint32_t)i) == (int)(eks & 1)) *++even_tail = (uint32_t)i;
    }
    for (i = 0; i < 4; i++) {
        extend_table_simple(odd_head,  &odd_tail,  (int)((oks >>= 1) & 1));
        extend_table_simple(even_head, &even_tail, (int)((eks >>= 1) & 1));
    }
    in = (in >> 16 & 0xff) | (in << 16) | (in & 0xff00);
    recover(odd_head, odd_tail, oks, even_head, even_tail, eks, 11, statelist, in << 1);
    free(odd_head);
    free(even_head);
    return statelist;
}

// ------------------------------------------- static-encrypted-nonce solver (Teuwen/Quarkslab)
static inline uint8_t oddparity8(uint8_t x) { return (uint8_t)parity((uint32_t)x); }

// Generate the Crypto1 candidate keys for one sector's static encrypted nonce.
// Mirrors Proxmark staticnested_1nt generate_keys(): recover LFSR states from the keystream
// ks1 = nt ^ nt_enc fed with (nt ^ uid), roll back one word, and keep states whose predicted
// last parity bit matches the observed encrypted-nonce parity.
static void gen_candidates(uint32_t uid, const Fm11Nonce& n, std::vector<uint64_t>& out) {
    out.clear();
    uint8_t nt_par_enc = 0;
    for (int i = 0; i < 4; i++)
        nt_par_enc |= (uint8_t)((((n.par_err >> i) & 1) ^ oddparity8((uint8_t)(n.nt_enc >> (8 * i)))) << i);
    uint32_t ks1 = n.nt ^ n.nt_enc;
    Crypto1State* rev = lfsr_recovery32(ks1, n.nt ^ uid);
    if (!rev) return;
    Crypto1State* rev0 = rev;
    const uint8_t lastpar1 = oddparity8((uint8_t)n.nt);
    Crypto1State st;
    while (rev->odd || rev->even) {
        uint64_t lfsr = 0;
        lfsr_rollback_word(rev, n.nt ^ uid, 0);
        crypto1_get_lfsr(rev, &lfsr);
        crypto1_init(&st, lfsr);
        crypto1_word(&st, n.nt ^ uid, 0);
        uint32_t ks2 = crypto1_word(&st, 0, 0);
        uint8_t lastpar2 = (uint8_t)((nt_par_enc & 1) ^ (uint8_t)((ks2 >> 24) & 1));
        if (lastpar1 == lastpar2) out.push_back(lfsr);
        rev++;
    }
    free(rev0);
    std::sort(out.begin(), out.end());
    out.erase(std::unique(out.begin(), out.end()), out.end());
}

} // anonymous namespace

int fm11rf08s_recover(uint32_t uid, const Fm11Nonce* nonces, int count,
                      int threshold, uint64_t* out_keys, int max_out) {
    if (!nonces || count <= 0 || threshold <= 0 || !out_keys || max_out <= 0) return 0;

    // Concatenate every sector's deduped candidate list; a key's multiplicity across the
    // merged array then equals the number of sectors it appears in.
    std::vector<uint64_t> merged;
    std::vector<uint64_t> cand;
    int used = 0;
    for (int i = 0; i < count; i++) {
        if (nonces[i].nt == 0 && nonces[i].nt_enc == 0) continue; // no capture for this sector
        gen_candidates(uid, nonces[i], cand);
        if (cand.empty()) continue;
        used++;
        merged.insert(merged.end(), cand.begin(), cand.end());
    }
    if (used < threshold || merged.empty()) return 0;

    std::sort(merged.begin(), merged.end());
    int n_out = 0;
    size_t i = 0;
    while (i < merged.size() && n_out < max_out) {
        size_t j = i + 1;
        while (j < merged.size() && merged[j] == merged[i]) j++;
        if ((int)(j - i) >= threshold) out_keys[n_out++] = merged[i];
        i = j;
    }
    return n_out;
}

// ---- self-test (no hardware): synthesize 3 sectors sharing one key, confirm exact recovery ----
namespace {
static void synth_nonce(uint64_t key, uint32_t uid, uint32_t nt, Fm11Nonce& out) {
    Crypto1State s;
    crypto1_init(&s, key);
    uint32_t ks1 = crypto1_word(&s, nt ^ uid, 0);
    uint32_t nt_enc = nt ^ ks1;
    uint32_t ks2 = crypto1_word(&s, 0, 0);
    uint8_t pe = 0;
    for (int i = 0; i < 4; i++) {
        uint8_t b = (uint8_t)(oddparity8((uint8_t)(nt >> (8 * i))) ^
                              oddparity8((uint8_t)(nt_enc >> (8 * i))) ^
                              (uint8_t)((ks2 >> (24 + i)) & 1));
        pe |= (uint8_t)(b << i);
    }
    out.nt = nt; out.nt_enc = nt_enc; out.par_err = pe;
}
} // anonymous namespace

bool fm11rf08s_selftest() {
    const uint64_t K = 0xA0B1C2D3E4F5ULL;
    const uint32_t uid = 0xA13E4902U;
    const uint32_t nts[3] = { 0xD14191B3U, 0x11223344U, 0x99AABBCCU };
    Fm11Nonce n[3];
    for (int i = 0; i < 3; i++) synth_nonce(K, uid, nts[i], n[i]);
    uint64_t keys[8];
    int got = fm11rf08s_recover(uid, n, 3, 3, keys, 8);
    return got == 1 && keys[0] == K;
}

} // namespace onyx
