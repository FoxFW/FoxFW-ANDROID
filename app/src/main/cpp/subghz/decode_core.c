#include "common_tool.h"
#include <lib/subghz/blocks/custom_btn.h>
#include <stdint.h>
#include <string.h>
#include <stdlib.h>
#include <stdio.h>
#include <stdarg.h>
#include <subghz/encode_plugin.h>
#include <toolbox/level_duration.h>
#include <flipper_application/flipper_application.h>

extern const SubGhzProtocol* oracle_tbl[];
extern const int oracle_n;

static __thread int fx_fired[512];        /* fired on the current duration */
static __thread int fx_hit[512];          /* fired at least once this capture */
static __thread char* fx_json[512];       /* latest decoded frame (JSON object) per protocol */
static __thread char fx_serial[512][24];  /* cleaned Serial per protocol (for Fiat/Hitag dedup) */
static __thread char fx_key[512][24];     /* cleaned Key per protocol (for CAME/Holtek dedup) */

/* Per-FIRE event list: every completed frame appends one event, so N presses of a rolling fob (each
 * a different code) surface as N entries, not one overwritten slot. Deduped by content below. */
#define FX_MAXEV 128
#define FX_BURST_US 500000L   /* firmware subghz_history 500ms burst: two protocols within it decoded the same signal */
static __thread char* fx_ev_json[FX_MAXEV];
static __thread char  fx_ev_name[FX_MAXEV][64];
static __thread char  fx_ev_serial[FX_MAXEV][24];
static __thread char  fx_ev_key[FX_MAXEV][24];
static __thread int   fx_ev_alive[FX_MAXEV];
static __thread int   fx_nev;
static __thread long  fx_ev_t[FX_MAXEV];
static __thread long  fx_tus;
static __thread char* fx_ev_ff[FX_MAXEV];   /* serialized decoded frame, fed back to the recon encoder */

/* Decode-ambiguity resolver, ported from firmware subghz_history.c (winner beats loser in a burst).
 * On one phone capture every fire is in a single burst, so the 500ms window always applies. */
static const struct { const char* winner; const char* loser; } fx_rules[] = {
    {"PSA GROUP","PSA OLD"}, {"Honda V5","Honda V9"}, {"VAG GROUP","Fiat Multi"},
    {"VAG GROUP","PSA OLD"}, {"BMW/Mini V3","PSA GROUP"}, {"BMW/Mini V3","PSA OLD"},
    {"Toyota","Honda V8"}, {"Toyota V0","Honda V8"}, {"Fiat V1","Renault V0"},
    {"Fiat V1","Hitag2"}, {"Hitag-2","Renault V0"}, {"Fiat V1","Honda V6"},
    {"Hitag-2","Honda V6"}, {"LDV V0","Ford V3"}, {"LDV V0","Fiat V2"},
    {"Jeep V0","Fiat V2"}, {"Honda V6","PSA GROUP"}, {"Honda V9","PSA GROUP"},
    {"Honda V6","Continental RKE"}, {"Honda V6","Kia V7"}, {"Microchip-HCS361","KeeLoq"},
    {"Microchip-HCS362","KeeLoq"}, {"Datsun Lada","Fiat V1"}, {"Datsun Lada","Hitag-2"},
    {"Chevrolet V0","Opel V1"}, {"PSA GROUP","Peugot V0"}, {"Fiat Ducato V0","FIAT SPA"},
    {"Fiat Ducato V0","Fiat V0"}, {"KIA/HYU V0","PSA GROUP"}, {"KIA/HYU V0","PSA OLD"},
    {"PSA GROUP","Continental RKE"}, {"Intertechno_V3","Princeton"}, {"LDV V0","PSA OLD"},
    {"LDV V0","PSA GROUP"}, {"LDV V0","Hitag2"}, {"X10","Honda V8"}, {"BMW V2","Nissan V0"},
    {"Fiat V1","Hitag-2"}, {"CAME","Holtek_HT12X"},
};
#define FX_NRULES ((int)(sizeof fx_rules / sizeof fx_rules[0]))

static void fx_cb(SubGhzProtocolDecoderBase* b, void* c){ (void)b; int i=(int)(intptr_t)c; fx_fired[i]=1; fx_hit[i]=1; }

static int32_t* fx_parse_raw(const char* txt, size_t* out_n){
    size_t cap=4096,n=0; int32_t* a=malloc(cap*sizeof(int32_t)); const char* p=txt;
    while((p=strstr(p,"RAW_Data:"))){ p+=9; const char* eol=strchr(p,'\n'); size_t len=eol?(size_t)(eol-p):strlen(p);
        const char* q=p; const char* end=p+len;
        while(q<end){ while(q<end&&(*q==' '||*q=='\t'||*q=='\r'))q++; if(q>=end)break; char* ep; long v=strtol(q,&ep,10); if(ep==q)break;
            if(n>=cap){cap*=2;a=realloc(a,cap*sizeof(int32_t));} a[n++]=(int32_t)v; q=ep; } p=eol?eol+1:end; }
    *out_n=n; return a; }

static uint32_t fx_u32(const char* txt, const char* key, uint32_t def){
    char pat[40]; int pl=snprintf(pat,sizeof pat,"%s:",key); const char* p=txt;
    while((p=strstr(p,pat))){ if(p==txt||p[-1]=='\n'){ return (uint32_t)strtoul(p+pl,NULL,10);} p+=pl; } return def; }

/* value string of a flipper_format "Key:" line (trimmed); 1 if found */
static int fx_val(const char* txt, const char* key, char* out, size_t osz){
    char pat[40]; int pl=snprintf(pat,sizeof pat,"%s:",key); const char* p=txt;
    while((p=strstr(p,pat))){ if(p==txt||p[-1]=='\n'){ const char* v=p+pl; while(*v==' ')v++;
        const char* e=v; while(*e&&*e!='\r'&&*e!='\n')e++; size_t l=(size_t)(e-v); if(l>=osz)l=osz-1; memcpy(out,v,l); out[l]=0; return 1; }
        p+=pl; } out[0]=0; return 0; }

/* strip spaces + leading zeros from a hex-byte string; keep "0" if all-zero/empty */
static void fx_hexclean(const char* in, char* out, size_t osz){
    size_t j=0; for(const char* p=in; *p && j+1<osz; p++){ if(*p==' '||*p=='\t')continue; out[j++]=*p; } out[j]=0;
    char* s=out; while(s[0]=='0'&&s[1])s++; if(s!=out) memmove(out,s,strlen(s)+1);
    if(!out[0]){ out[0]='0'; out[1]=0; } }

/* decimal, or hex-bytes (contains space / a-f), -> uint64 */
static int fx_num(const char* v, uint64_t* out){
    if(!v||!v[0])return 0; int hx=0; for(const char* p=v;*p;p++){ if(*p==' '||(*p>='a'&&*p<='f')||(*p>='A'&&*p<='F'))hx=1; }
    if(hx){ char t[72]; size_t j=0; for(const char* p=v;*p&&j+1<sizeof t;p++) if(*p!=' ')t[j++]=*p; t[j]=0; *out=strtoull(t,NULL,16); }
    else *out=strtoull(v,NULL,10);
    return 1; }

static void fx_jesc(const char* src, char* dst, size_t dsz){
    size_t j=0; for(const char* p=src; *p && j+2<dsz; p++){ unsigned char c=(unsigned char)*p;
        if(c=='"'||c=='\\'){ dst[j++]='\\'; dst[j++]=c; }
        else if(c=='\n'){ dst[j++]='\\'; dst[j++]='n'; }
        else if(c=='\r'){ dst[j++]='\\'; dst[j++]='r'; }
        else if(c=='\t'){ dst[j++]='\\'; dst[j++]='t'; }
        else if(c<0x20){ /* drop other control chars */ }
        else dst[j++]=c; }
    dst[j]=0; }

static size_t apnd(char* b, size_t cap, size_t o, const char* fmt, ...){
    if(o>=cap) return o; va_list ap; va_start(ap,fmt); int w=vsnprintf(b+o,cap-o,fmt,ap); va_end(ap);
    if(w<0) return o; o+=(size_t)w; if(o>cap)o=cap; return o; }

/* Serialize + stringify the decoder that just fired; store a JSON frame + serial/key in fx_* . */
static void fx_capture(int i, void* dec, SubGhzRadioPreset* preset){
    const SubGhzProtocol* P=oracle_tbl[i]; if(!P->decoder) return;
    char bit[24]="",key[200]="",serial[96]="",btn[48]="",cnt[64]="",mf[80]="",h2k[64]="";
    char* ser_text=NULL;
    if(P->decoder->serialize){
        FlipperFormat* ff=flipper_format_string_alloc();
        P->decoder->serialize(dec, ff, preset);
        char* t=ff_text(ff);
        if(t){ fx_val(t,"Bit",bit,sizeof bit); fx_val(t,"Key",key,sizeof key);
               fx_val(t,"Serial",serial,sizeof serial); fx_val(t,"Btn",btn,sizeof btn);
               fx_val(t,"Cnt",cnt,sizeof cnt); fx_val(t,"Manufacture",mf,sizeof mf); fx_val(t,"Hitag2 Key",h2k,sizeof h2k); } ser_text=t;
        flipper_format_free(ff);
    }
    char disp[600]="";
    if(P->decoder->get_string){ FuriString* s=furi_string_alloc(); P->decoder->get_string(dec,s);
        const char* cs=furi_string_get_cstr(s); if(cs){ size_t l=strlen(cs); if(l>=sizeof disp)l=sizeof disp-1; memcpy(disp,cs,l); disp[l]=0; } furi_string_free(s); }

    char csr[24]="", cky[24]="";
    if(serial[0]) fx_hexclean(serial, csr, sizeof csr);
    if(key[0])    fx_hexclean(key,    cky, sizeof cky);

    /* #280: split protocols externalise get_string to a .fal we don't ship on the phone, so only the
     * slim fallback ("... Decode on SD unavailable") is produced. Rebuild a full decode string from the
     * already-serialized fields (serial/key/btn/cnt/mf) so the UI shows real decode text, not a stub. */
    if(disp[0]==0 || strstr(disp,"Decode on SD")){
        size_t dd=0;
        dd=apnd(disp,sizeof disp,dd,"%s %sbit", P->name?P->name:"", bit[0]?bit:"?");
        if(key[0])    dd=apnd(disp,sizeof disp,dd,"\r\nKey:0x%s", cky[0]?cky:key);
        if(serial[0]) dd=apnd(disp,sizeof disp,dd,"\r\nSn:0x%s", csr[0]?csr:serial);
        if(btn[0])    dd=apnd(disp,sizeof disp,dd,"  Btn:%s", btn);
        if(cnt[0])    dd=apnd(disp,sizeof disp,dd,"  Cnt:%s", cnt);
        if(mf[0] && strcmp(mf,"Unknown")!=0 && strcmp(mf,"0")!=0) dd=apnd(disp,sizeof disp,dd,"\r\nMf:%s", mf);
        (void)dd;
    }
    char serhex[200]=""; if(serial[0]) fx_hexclean(serial,serhex,sizeof serhex); else if(key[0]) fx_hexclean(key,serhex,sizeof serhex);
    char dispj[1300]; fx_jesc(disp,dispj,sizeof dispj);
    char nmj[200]; fx_jesc(P->name?P->name:"",nmj,sizeof nmj);
    char obj[4096]; size_t o=0;
    o=apnd(obj,sizeof obj,o,"{\"make\":\"%s\"",nmj);
    { const char* knd=(P->type==SubGhzProtocolTypeDynamic)?"rolling":(P->type==SubGhzProtocolTypeStatic)?"fixed":(P->type==SubGhzProtocolTypeTpms)?"sensor":0;
      if(knd) o=apnd(obj,sizeof obj,o,",\"kind\":\"%s\"",knd); }
    if(serhex[0]) o=apnd(obj,sizeof obj,o,",\"serial_hex\":\"%s\"",serhex);
    if(bit[0])    o=apnd(obj,sizeof obj,o,",\"bits\":%ld",strtol(bit,NULL,10));
    uint64_t bv; if(btn[0]&&fx_num(btn,&bv)) o=apnd(obj,sizeof obj,o,",\"btn\":%llu",(unsigned long long)bv);
    uint64_t cv; if(cnt[0]&&fx_num(cnt,&cv)) o=apnd(obj,sizeof obj,o,",\"cnt\":%llu",(unsigned long long)cv);
    if(mf[0] && strcmp(mf,"Unknown")!=0 && strcmp(mf,"0")!=0){ char mfj[160]; fx_jesc(mf,mfj,sizeof mfj); o=apnd(obj,sizeof obj,o,",\"mf\":\"%s\"",mfj); }
    { int cr=((mf[0]&&strcmp(mf,"Unknown")!=0&&strcmp(mf,"0")!=0)||h2k[0])?1:0; o=apnd(obj,sizeof obj,o,",\"cracked\":%s",cr?"true":"false"); }
    if(disp[0])   o=apnd(obj,sizeof obj,o,",\"disp\":\"%s\"",dispj);
    o=apnd(obj,sizeof obj,o,"}");
    (void)o;
    if(fx_nev < FX_MAXEV){ int e=fx_nev++;
        snprintf(fx_ev_name[e],   sizeof fx_ev_name[e],   "%s", P->name?P->name:"");
        snprintf(fx_ev_serial[e], sizeof fx_ev_serial[e], "%s", csr);
        snprintf(fx_ev_key[e],    sizeof fx_ev_key[e],    "%s", cky);
        fx_ev_t[e]=fx_tus; fx_ev_ff[e]=ser_text; ser_text=NULL; fx_ev_alive[e]=1; fx_ev_json[e]=strdup(obj); }
    free(ser_text);
}

/* Dedup the per-fire event list, two passes:
 *  1. Collapse identical repeats (same proto+serial+key) — a fob re-sends one press ~10x; distinct
 *     presses of a rolling fob differ in Key (the rolling code) so they survive as separate entries.
 *  2. Cross-protocol winner/loser (subghz_history.c rules): drop a loser event when its winning
 *     protocol decoded the SAME transmission, paired by time (within one 500ms burst) rather than by
 *     a serial/key match — Fiat V1 and its Hitag-2 shadow serialize different serials but fire together. */
static void fx_dedup(void){
    for(int a=0;a<fx_nev;a++){ if(!fx_ev_alive[a])continue;
        for(int b=a+1;b<fx_nev;b++) if(fx_ev_alive[b] && !strcmp(fx_ev_name[a],fx_ev_name[b]) && !strcmp(fx_ev_serial[a],fx_ev_serial[b]) && !strcmp(fx_ev_key[a],fx_ev_key[b])) fx_ev_alive[b]=0; }
    for(int e=0;e<fx_nev;e++){ if(!fx_ev_alive[e])continue;
        for(int r=0;r<FX_NRULES && fx_ev_alive[e];r++){ if(strcmp(fx_ev_name[e],fx_rules[r].loser))continue;
            for(int w=0;w<fx_nev;w++){ if(!fx_ev_alive[w]||strcmp(fx_ev_name[w],fx_rules[r].winner))continue;
                long dt=fx_ev_t[w]-fx_ev_t[e]; if(dt<0)dt=-dt; if(dt<=FX_BURST_US){ fx_ev_alive[e]=0; break; } } } }
}

/* Look up a protocol's kind (rolling/fixed/sensor) by its firmware name. Caller frees. */
char* foxkind(const char* name){
    for(int i=0;i<oracle_n;i++){ const char* n=oracle_tbl[i]->name;
        if(n && name && strcmp(n,name)==0){ SubGhzProtocolType ty=oracle_tbl[i]->type;
            return strdup(ty==SubGhzProtocolTypeDynamic?"rolling":ty==SubGhzProtocolTypeStatic?"fixed":ty==SubGhzProtocolTypeTpms?"sensor":""); } }
    return strdup(""); }

/* Shared decode: alloc decoders, feed the RAW, capture + dedup the per-fire events. Leaves fx_nev
 * events populated (json/serial/key/ff). Fills *preset (caller frees preset->name). */
static void fx_decode_cap(const char* txt, SubGhzRadioPreset* preset, int max_frames){
    extern void fx_ks_reset_mf(void); fx_ks_reset_mf(); /* clear shared-keystore mfname/kl_type a prior forge left */
    memset(&subghz_block_generic_global, 0, sizeof(subghz_block_generic_global)); /* clear generic-global cnt/btn override + length state a prior forge left */
    subghz_custom_btns_reset(); /* clear any custom-btn/prog-mode state a prior forge left, so decode starts clean */
    size_t n=0; int32_t* raw=fx_parse_raw(txt,&n);
    SubGhzProtocolFlag cap_mod=0; const char* pp=strstr(txt,"Preset:");
    if(pp){ char pb[160]; const char* e=strchr(pp,'\n'); size_t l=e?(size_t)(e-pp):strlen(pp); if(l>159)l=159; memcpy(pb,pp,l); pb[l]=0;
        if(strstr(pb,"Ook"))cap_mod=SubGhzProtocolFlag_AM; else if(strstr(pb,"FSK"))cap_mod=SubGhzProtocolFlag_FM; }
    preset->name=furi_string_alloc_set_str(cap_mod==SubGhzProtocolFlag_FM?"FuriHalSubGhzPreset2FSKDev476Async":"FuriHalSubGhzPresetOok650Async");
    preset->frequency=fx_u32(txt,"Frequency",433920000); preset->data=NULL; preset->data_size=0;

    void* d[512]; fx_nev=0; fx_tus=0;
    for(int i=0;i<oracle_n;i++){ fx_hit[i]=0; fx_json[i]=NULL; fx_serial[i][0]=0; fx_key[i][0]=0; d[i]=NULL; const SubGhzProtocol* p=oracle_tbl[i];
        if(!(p->flag&SubGhzProtocolFlag_Decodable))continue;
        if(cap_mod){ SubGhzProtocolFlag pm=p->flag&(SubGhzProtocolFlag_AM|SubGhzProtocolFlag_FM); if(pm!=0&&(pm&cap_mod)==0)continue; }
        if(!p->decoder||!p->decoder->alloc)continue;
        d[i]=p->decoder->alloc((SubGhzEnvironment*)1); if(p->decoder->reset)p->decoder->reset(d[i]);
        subghz_protocol_decoder_base_set_decoder_callback(d[i],fx_cb,(void*)(intptr_t)i); }

    for(size_t k=0;k<n;k++){ int32_t v=raw[k]; bool lv=v>0; uint32_t du=(uint32_t)(v>0?v:-v); fx_tus+=du;
        for(int i=0;i<oracle_n;i++) fx_fired[i]=0;
        for(int i=0;i<oracle_n;i++) if(d[i]) oracle_tbl[i]->decoder->feed(d[i],lv,du);
        int any=0; for(int i=0;i<oracle_n;i++) if(fx_fired[i]) any=1;
        if(any){ for(int i=0;i<oracle_n;i++) if(fx_fired[i]&&d[i]){ fx_capture(i,d[i],preset);
                 if(oracle_tbl[i]->decoder->reset) oracle_tbl[i]->decoder->reset(d[i]); } }
        if(max_frames && fx_nev>=max_frames) break; /* encode/forge need only the first few frames (dedup picks the winner); don't re-process a huge live-RX buffer */ }

    fx_dedup();
    for(int i=0;i<oracle_n;i++) if(d[i]&&oracle_tbl[i]->decoder->free) oracle_tbl[i]->decoder->free(d[i]);
    free(raw);
}
static void fx_decode(const char* txt, SubGhzRadioPreset* preset){ fx_decode_cap(txt, preset, 0); }

static void fx_free_events(void){ for(int e=0;e<fx_nev;e++){ free(fx_ev_json[e]); fx_ev_json[e]=NULL; free(fx_ev_ff[e]); fx_ev_ff[e]=NULL; } }

/* Returns a malloc'd JSON array of decoded frames (one per fired protocol, after dedup). Caller frees. */
char* foxdecode_raw(const char* txt){
    SubGhzRadioPreset preset; fx_decode(txt,&preset);
    size_t cap=16384,len=0; char* out=malloc(cap); out[0]='['; len=1; int first=1;
    for(int e=0;e<fx_nev;e++){ if(fx_ev_alive[e]&&fx_ev_json[e]){ size_t m=strlen(fx_ev_json[e]);
        while(len+m+3>=cap){cap*=2;out=realloc(out,cap);} if(!first)out[len++]=','; memcpy(out+len,fx_ev_json[e],m); len+=m; first=0; } }
    out[len++]=']'; out[len]=0;
    fx_free_events(); furi_string_free(preset.name); return out;
}

/* ---- Native recon encoder: rebuild a clean RAW from the decoded frame via the firmware's
 * enc_recon_manchester / enc_recon_pwm plugins (compiled in). The decoded frame is re-serialized and
 * fed to the encoder's deserialize; yield gives the idealized upload. Reproduces the captured code. ---- */
extern const FlipperAppPluginDescriptor* enc_recon_manchester_ep(void);
extern const FlipperAppPluginDescriptor* enc_recon_pwm_ep(void);
static const SubGhzProtocolEncoder* fx_recon_vt(const FlipperAppPluginDescriptor* (*ep)(void)){
    const FlipperAppPluginDescriptor* d=ep(); if(!d||!d->entry_point) return NULL;
    const SubGhzEncodePluginEntry* e=(const SubGhzEncodePluginEntry*)d->entry_point; return e->encoder;
}
static char* fx_recon_build(const char* ff_text, const SubGhzProtocolEncoder* enc, uint32_t freq, const char* presetname){
    if(!ff_text||!enc||!enc->alloc||!enc->deserialize||!enc->yield) return NULL;
    FlipperFormat* ff=ff_from(ff_text);
    void* ctx=enc->alloc((SubGhzEnvironment*)1);
    SubGhzProtocolStatus st=enc->deserialize(ctx, ff);
    if(st!=SubGhzProtocolStatusOk){ if(enc->free)enc->free(ctx); flipper_format_free(ff); return NULL; }
    size_t cap=8192,cnt=0; int32_t* dur=malloc(cap*sizeof(int32_t));
    for(int g=0; g<16384; g++){ LevelDuration ld=enc->yield(ctx);
        if(level_duration_is_reset(ld)) break;
        uint32_t du=level_duration_get_duration(ld); bool lv=level_duration_get_level(ld);
        if(du==0) continue;
        int32_t s= lv ? (int32_t)du : -(int32_t)du;
        if(cnt>0 && ((dur[cnt-1]>0)==(s>0))){ dur[cnt-1]+=s; continue; }
        if(cnt>=cap){cap*=2;dur=realloc(dur,cap*sizeof(int32_t));}
        dur[cnt++]=s; }
    if(enc->stop)enc->stop(ctx); if(enc->free)enc->free(ctx); flipper_format_free(ff);
    if(cnt<8){ free(dur); return NULL; }
    size_t ocap=cnt*12+1024, ol=0; char* out=malloc(ocap);
    ol+=snprintf(out+ol,ocap-ol,"Filetype: Flipper SubGhz RAW File\nVersion: 1\nFrequency: %u\nPreset: %s\nProtocol: RAW\n",(unsigned)freq,presetname&&presetname[0]?presetname:"FuriHalSubGhzPresetOok650Async");
    for(size_t k=0;k<cnt;){ ol+=snprintf(out+ol,ocap-ol,"RAW_Data:");
        for(size_t j=0;j<512 && k<cnt;j++,k++) ol+=snprintf(out+ol,ocap-ol," %d",(int)dur[k]);
        ol+=snprintf(out+ol,ocap-ol,"\n"); }
    free(dur); return out;
}
/* Only protocols whose native serialize round-trips through the firmware recon plugin (host-verified)
 * are attempted — others fall back to RAW replay. Expand as each is verified; keeps the .so crash-safe
 * (some plugin paths fault on an incompatible frame). */
static int fx_recon_selfcheck(const char* raw, const char* name, const char* ser, const char* key){
    SubGhzRadioPreset pr; fx_decode(raw,&pr);
    int ok=0;
    for(int e=0;e<fx_nev;e++){ if(!fx_ev_alive[e])continue;
        if(!strcmp(fx_ev_name[e],name) && !strcmp(fx_ev_serial[e],ser) && !strcmp(fx_ev_key[e],key)){ ok=1; break; } }
    fx_free_events(); furi_string_free(pr.name);
    return ok;
}
/* Returns a clean reconstructed RAW .sub for the first decoded frame, or "" if no recon spec covers it. */
char* foxencode_raw(const char* txt){
    SubGhzRadioPreset preset; fx_decode_cap(txt,&preset,16);
    uint32_t freq=preset.frequency; char pn[96]; snprintf(pn,sizeof pn,"%s",furi_string_get_cstr(preset.name));
    char want_name[64]="", want_ser[24]="", want_key[24]=""; char* ff=NULL;
    for(int e=0;e<fx_nev;e++){ if(fx_ev_alive[e]&&fx_ev_ff[e]){
        snprintf(want_name,sizeof want_name,"%s",fx_ev_name[e]);
        snprintf(want_ser, sizeof want_ser, "%s",fx_ev_serial[e]);
        snprintf(want_key, sizeof want_key, "%s",fx_ev_key[e]);
        ff=strdup(fx_ev_ff[e]); break; } }
    fx_free_events(); furi_string_free(preset.name);
    if(!ff) return strdup("");
    char* res=NULL;
    for(int pass=0; pass<2 && !res; pass++){
        char* cand=fx_recon_build(ff,
            pass==0 ? fx_recon_vt(enc_recon_manchester_ep) : fx_recon_vt(enc_recon_pwm_ep), freq, pn);
        if(!cand) continue;
        if(fx_recon_selfcheck(cand, want_name, want_ser, want_key)) res=cand; else free(cand);
    }
    free(ff);
    return res?res:strdup("");
}

/* ---- Genuine fresh-counter forge: drive a protocol's REAL firmware encoder (the enc_X.c
 * plugin, compiled into the .so with its .fal host-indirection stripped) to produce the NEXT
 * rolling code as a RAW .sub. Unlike foxencode_raw (clean same-counter reconstruction), this
 * re-encrypts with counter+1 via the firmware crypto, so the forged frame's Key differs — the
 * self-check therefore matches name+serial only (the counter is meant to advance). Returns ""
 * when no genuine encoder covers the decoded protocol or the forge doesn't self-verify. ---- */
extern const FlipperAppPluginDescriptor* enc_gm_ep(void);
extern const FlipperAppPluginDescriptor* enc_honda_v4_ep(void);
extern const FlipperAppPluginDescriptor* enc_keeloq_ep(void);
extern const FlipperAppPluginDescriptor* enc_alutech_at_4n_ep(void);
extern const FlipperAppPluginDescriptor* enc_beninca_arc_ep(void);
extern const FlipperAppPluginDescriptor* enc_came_atomo_ep(void);
extern const FlipperAppPluginDescriptor* enc_ditec_gol4_ep(void);
extern const FlipperAppPluginDescriptor* enc_faac_slh_ep(void);
extern const FlipperAppPluginDescriptor* enc_fiat_v1_ep(void);
extern const FlipperAppPluginDescriptor* enc_fiat_v2_ep(void);
extern const FlipperAppPluginDescriptor* enc_hay21_ep(void);
extern const FlipperAppPluginDescriptor* enc_hyundai_kia_rio_ep(void);
extern const FlipperAppPluginDescriptor* enc_jarolift_ep(void);
extern const FlipperAppPluginDescriptor* enc_kia_v3_v4_ep(void);
extern const FlipperAppPluginDescriptor* enc_kinggates_stylo_4k_ep(void);
extern const FlipperAppPluginDescriptor* enc_nice_flor_s_ep(void);
extern const FlipperAppPluginDescriptor* enc_phoenix_v2_ep(void);
extern const FlipperAppPluginDescriptor* enc_porsche_touareg_ep(void);
extern const FlipperAppPluginDescriptor* enc_renault_v1_ep(void);
extern const FlipperAppPluginDescriptor* enc_santa_fe_ep(void);
extern const FlipperAppPluginDescriptor* enc_scher_khan_ep(void);
extern const FlipperAppPluginDescriptor* enc_secplus_v1_ep(void);
extern const FlipperAppPluginDescriptor* enc_secplus_v2_ep(void);
extern const FlipperAppPluginDescriptor* enc_sheriff_cfm_ep(void);
extern const FlipperAppPluginDescriptor* enc_somfy_keytis_ep(void);
extern const FlipperAppPluginDescriptor* enc_somfy_telis_ep(void);
extern const FlipperAppPluginDescriptor* enc_star_line_ep(void);
extern const FlipperAppPluginDescriptor* enc_vag_ep(void);
typedef const FlipperAppPluginDescriptor* (*fx_ep_fn)(void);
/* protocol decoder .name -> its genuine (crypto/rolling) encoder entry point. foxforge_raw drives
 * these via the generic fx_recon_build path; the enc_<proto>.c plugins are compiled into the .so
 * with their .fal host-indirection stripped (see FOXFW_ANDROID_NATIVE_GENUINE_ENCODER doc). */
static const struct { const char* name; fx_ep_fn ep; } fx_genuine_tbl[] = {
    {"KeeLoq", enc_keeloq_ep},
    {"GM", enc_gm_ep},
    {"Honda V4", enc_honda_v4_ep},
    {"Alutech AT-4N", enc_alutech_at_4n_ep},
    {"Beninca ARC", enc_beninca_arc_ep},
    {"CAME Atomo", enc_came_atomo_ep},
    {"Ditec GOL4", enc_ditec_gol4_ep},
    {"Faac SLH", enc_faac_slh_ep},
    {"Fiat V1", enc_fiat_v1_ep},
    {"Fiat V2", enc_fiat_v2_ep},
    {"Hay21", enc_hay21_ep},
    {"Hyundai/Kia RIO", enc_hyundai_kia_rio_ep},
    {"Jarolift", enc_jarolift_ep},
    {"KIA/HYU V3/V4", enc_kia_v3_v4_ep},
    {"KingGates Stylo4k", enc_kinggates_stylo_4k_ep},
    {"Nice FloR-S", enc_nice_flor_s_ep},
    {"Phoenix_V2", enc_phoenix_v2_ep},
    {"Porsche Touareg", enc_porsche_touareg_ep},
    {"Hitag-2", enc_renault_v1_ep},
    {"SantaFe 13-16", enc_santa_fe_ep},
    {"Scher-Khan", enc_scher_khan_ep},
    {"Security+ 1.0", enc_secplus_v1_ep},
    {"Security+ 2.0", enc_secplus_v2_ep},
    {"Sheriff CFM", enc_sheriff_cfm_ep},
    {"Somfy Keytis", enc_somfy_keytis_ep},
    {"Somfy Telis", enc_somfy_telis_ep},
    {"Star Line", enc_star_line_ep},
    {"VAG GROUP", enc_vag_ep},
};
static fx_ep_fn fx_genuine_ep(const char* name){
    if(!name) return NULL;
    for(size_t i=0;i<sizeof(fx_genuine_tbl)/sizeof(fx_genuine_tbl[0]);i++)
        if(!strcmp(name, fx_genuine_tbl[i].name)) return fx_genuine_tbl[i].ep;
    return NULL;
}
static int fx_forge_selfcheck(const char* raw, const char* name, const char* ser){
    SubGhzRadioPreset pr; fx_decode(raw,&pr);
    int ok=0;
    for(int e=0;e<fx_nev;e++){ if(!fx_ev_alive[e])continue;
        if(!strcmp(fx_ev_name[e],name) && !strcmp(fx_ev_serial[e],ser)){ ok=1; break; } }
    fx_free_events(); furi_string_free(pr.name);
    return ok;
}
/* btn<0 keeps the captured button; cnt<0 auto-advances (firmware counter+1); otherwise the firmware
 * encoder's global button/counter overrides are applied so the app's D-pad selection and UI-tracked
 * counter drive the forge (repeat presses advance correctly). */
char* foxforge_raw_ex(const char* txt, int btn, long cnt){
    SubGhzRadioPreset preset; fx_decode_cap(txt,&preset,16);
    uint32_t freq=preset.frequency; char pn[96]; snprintf(pn,sizeof pn,"%s",furi_string_get_cstr(preset.name));
    char want_name[64]="", want_ser[24]=""; char* ff=NULL;
    for(int e=0;e<fx_nev;e++){ if(fx_ev_alive[e]&&fx_ev_ff[e]){
        snprintf(want_name,sizeof want_name,"%s",fx_ev_name[e]);
        snprintf(want_ser, sizeof want_ser, "%s",fx_ev_serial[e]);
        ff=strdup(fx_ev_ff[e]); break; } }
    fx_free_events(); furi_string_free(preset.name);
    if(!ff) return strdup("");
    fx_ep_fn ep = fx_genuine_ep(want_name);
    if(!ep){ free(ff); return strdup(""); }
    /* set overrides AFTER fx_decode (which clears generic_global) and BEFORE the encoder runs */
    /* override_get masks the value by *_length_bit (0 after our generic_global reset -> would mask to
     * 0); set the mask width to full so the in-range btn/cnt pass through unchanged. */
    if(btn>=0){ subghz_block_generic_global.btn_length_bit = 8;  subghz_block_generic_global_button_override_set((uint8_t)btn); }
    if(cnt>=0){ subghz_block_generic_global.cnt_length_bit = 32; subghz_block_generic_global_counter_override_set((uint32_t)cnt); }
    char* cand=fx_recon_build(ff, fx_recon_vt(ep), freq, pn);
    free(ff);
    if(!cand) return strdup("");
    int ok = fx_forge_selfcheck(cand, want_name, want_ser);
    char* res = ok ? strdup(cand) : strdup(""); /* return a fresh buffer; the self-check decode manages its own event memory */
    free(cand);
    return res;
}
char* foxforge_raw(const char* txt){ return foxforge_raw_ex(txt, -1, -1); }
/* Firmware's curated d-pad labels for a protocol (custom_btn_labels.c): JSON of {dir,label} for the
 * directions the firmware names (empty [] for single-button / unlisted protocols). */
char* foxbtnlabels(const char* name){
    char o[256]="["; int p=1, any=0;
    if(name) for(uint8_t d=1; d<=4; d++){
        const char* lbl = subghz_custom_btn_get_label_for_proto(name, d);
        if(!lbl) continue;
        p += snprintf(o+p, sizeof o-(size_t)p, "%s{\"dir\":%u,\"label\":\"%s\"}", any?",":"", d, lbl);
        any=1;
    }
    snprintf(o+p, sizeof o-(size_t)p, "]");
    return strdup(o);
}
