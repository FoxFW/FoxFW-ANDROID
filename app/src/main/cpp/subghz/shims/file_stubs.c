#include <storage/storage.h>
#include <toolbox/stream/stream.h>
#include <toolbox/stream/string_stream.h>
#include <stdlib.h>
#include <stdio.h>
#include <string.h>

static char fx_ext_root[1024] = "";

void fx_set_ext_root(const char* p) {
    if(!p) { fx_ext_root[0] = 0; return; }
    size_t n = strlen(p);
    if(n >= sizeof(fx_ext_root)) n = sizeof(fx_ext_root) - 1;
    memcpy(fx_ext_root, p, n);
    fx_ext_root[n] = 0;
    while(n > 0 && (fx_ext_root[n - 1] == '/' || fx_ext_root[n - 1] == '\\')) {
        fx_ext_root[--n] = 0;
    }
}

const char* fx_get_ext_root(void) {
    return fx_ext_root;
}

static int fx_resolve(const char* path, char* out, size_t outsz) {
    const char* root = fx_ext_root[0] ? fx_ext_root : getenv("FOX_EXT_ROOT");
    if(!root || !root[0] || !path) return 0;
    const char* rel = path;
    if(strncmp(rel, "/ext/", 5) == 0) rel += 5;
    else if(strncmp(rel, "/any/", 5) == 0) rel += 5;
    else if(rel[0] == '/') rel += 1;
    int k = snprintf(out, outsz, "%s/%s", root, rel);
    return (k > 0 && (size_t)k < outsz);
}

Stream* buffered_file_stream_alloc(Storage* s) {
    (void)s;
    return string_stream_alloc();
}

bool buffered_file_stream_open(Stream* s, const char* p, FS_AccessMode a, FS_OpenMode m) {
    (void)a;
    (void)m;
    if(!s) return false;
    char full[1200];
    if(!fx_resolve(p, full, sizeof(full))) return false;
    FILE* f = fopen(full, "rb");
    if(!f) return false;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    if(n < 0) { fclose(f); return false; }
    fseek(f, 0, SEEK_SET);
    char* buf = (char*)malloc((size_t)n + 1);
    if(!buf) { fclose(f); return false; }
    size_t rd = fread(buf, 1, (size_t)n, f);
    fclose(f);
    buf[rd] = 0;
    stream_clean(s);
    stream_write(s, (const uint8_t*)buf, rd);
    stream_rewind(s);
    free(buf);
    return true;
}

bool buffered_file_stream_close(Stream* s) {
    (void)s;
    return true;
}

bool buffered_file_stream_sync(Stream* s) {
    (void)s;
    return true;
}

Stream* file_stream_alloc(Storage* s) {
    (void)s;
    return string_stream_alloc();
}

bool file_stream_open(Stream* s, const char* p, FS_AccessMode a, FS_OpenMode m) {
    return buffered_file_stream_open(s, p, a, m);
}

bool file_stream_close(Stream* s) {
    (void)s;
    return true;
}
