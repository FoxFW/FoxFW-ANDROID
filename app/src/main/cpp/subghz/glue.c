#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>
#include <lib/subghz/subghz_keystore.h>
#include <lib/subghz/subghz_keystore_i.h>
/* external encode plugin (.fal) — TX only, never called in a feed()/decode run */
void* subghz_encoder_external_alloc(void* env){(void)env;return (void*)0;}
void  subghz_encoder_external_free(void* c){(void)c;}
int   subghz_encoder_external_deserialize(void* c, void* ff){(void)c;(void)ff;return 0;}
void  subghz_encoder_external_stop(void* c){(void)c;}
/* LevelDuration is 32-bit; return reset sentinel 0 */
uint32_t subghz_encoder_external_yield(void* c){(void)c;return 0;}
/* external decode plugin (.fal) — get_string only, not the serial/btn/cnt core */
/* storage record: harness has no SD; key-file reads simply find nothing */
void* furi_record_open(const char* n){(void)n;return (void*)0;}
void  furi_record_close(const char* n){(void)n;}
/* keystore iteration over the in-RAM key array (fx_ks_populate loads the embedded
 * 299-key blob into instance->data). Replaces the old empty-keystore stub so KeeLoq and
 * the other keystore crypto protocols crack/derive natively instead of raw-key passthrough. */
struct SubGhzKeystoreIter { SubGhzKeystore* ks; size_t idx; SubGhzKey cur; };
SubGhzKeystoreIter* subghz_keystore_iter_alloc(SubGhzKeystore* instance){
    SubGhzKeystoreIter* it = calloc(1, sizeof(*it));
    it->ks = instance; it->idx = 0; it->cur.name = furi_string_alloc();
    return it;
}
const SubGhzKey* subghz_keystore_iter_next(SubGhzKeystoreIter* it){
    if(!it || !it->ks) return NULL;
    if(it->idx >= SubGhzKeyArray_size(it->ks->data)) return NULL;
    const SubGhzKey* e = SubGhzKeyArray_cget(it->ks->data, it->idx++);
    furi_string_set(it->cur.name, e->name); it->cur.key = e->key; it->cur.type = e->type;
    return &it->cur;
}
void subghz_keystore_iter_free(SubGhzKeystoreIter* it){
    if(it){ if(it->cur.name) furi_string_free(it->cur.name); free(it); }
}
/* keep_name: intern into a static dedup pool so the returned pointer outlives the iterator
 * (the decoder stores it as manufacture_name and uses it after iteration ends). */
const char* subghz_keystore_keep_name(SubGhzKeystore* instance, const char* name){
    (void)instance; static char* pool[512]; static int pooln=0;
    if(!name) return "";
    for(int i=0;i<pooln;i++) if(!strcmp(pool[i], name)) return pool[i];
    if(pooln < (int)(sizeof(pool)/sizeof(pool[0]))){ char* d=strdup(name); if(d){ pool[pooln++]=d; return d; } }
    return name;
}
const char* subghz_environment_get_alutech_at_4n_rainbow_table_file_name(){return "alutech_at_4n";}
const char* subghz_environment_get_nice_flor_s_rainbow_table_file_name(){return "nice_flor_s";}
size_t memmgr_get_free_heap(void){return 1024UL*1024UL;}
uint32_t furi_hal_rtc_get_timestamp(void){return 0;}
