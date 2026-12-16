#include <furi.h>
#include <lib/subghz/protocols/base.h>
#include <lib/subghz/types.h>
#include <lib/subghz/blocks/generic.h>
#include <flipper_format/flipper_format.h>
#include <flipper_format/flipper_format_i.h>
#include <toolbox/stream/stream.h>
extern int xl_on; extern const char* xl_phase;
static char* ff_text(FlipperFormat* ff) { Stream* s = flipper_format_get_raw_stream(ff); size_t n = stream_size(s); char* b = calloc(1, n + 1); stream_seek(s, 0, StreamOffsetFromStart); stream_read(s, (uint8_t*)b, n); return b; }
static FlipperFormat* ff_from(const char* text) { FlipperFormat* ff = flipper_format_string_alloc(); Stream* s = flipper_format_get_raw_stream(ff); stream_write_cstring(s, text); stream_rewind(s); return ff; }
static char* slurp(const char* path) { FILE* f = fopen(path, "rb"); if(!f) { fprintf(stderr, "cannot open %s\n", path); exit(2); } fseek(f, 0, SEEK_END); long n = ftell(f); fseek(f, 0, SEEK_SET); char* b = calloc(1, n + 1); fread(b, 1, n, f); fclose(f); return b; }
static void gs(const char* tag, const SubGhzProtocol* p, void* dec) { if(!p->decoder->get_string) return; FuriString* s = furi_string_alloc(); p->decoder->get_string(dec, s); char buf[600]; snprintf(buf, sizeof(buf), "%s", furi_string_get_cstr(s)); for(char* c = buf; *c; c++) if(*c == '\r' || *c == '\n') *c = ' '; fprintf(stderr, "GS|%s|%s\n", tag, buf); }
