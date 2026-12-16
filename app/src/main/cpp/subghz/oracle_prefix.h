#pragma once
/* Force-included into every foxdecode translation unit (CMake -include). Provides the few
 * declarations the firmware decoders rely on transitively but our minimal furi stubs don't,
 * so clang (stricter than gcc on implicit declarations) compiles them. */
#include <stddef.h>
#include <stdint.h>

typedef struct FuriMutex FuriMutex;
#ifndef RECORD_STORAGE
#define RECORD_STORAGE "storage"
#endif

/* <math.h> is shadowed on our include path by the firmware's blocks/math.h (a bit-macro header),
 * so declare the one libm function the decoders use (bin_raw pulse timing) directly. */
float roundf(float);

/* defined in glue.c; the firmware declares it in core/memmgr.h which our stubs omit */
size_t memmgr_get_free_heap(void);
void* furi_record_open(const char* name);
void furi_record_close(const char* name);

/* Flipper SD path macros (storage is stubbed on-phone; keys come from compiled-in arrays). */
#ifndef EXT_PATH
#define EXT_PATH(path) ("/ext/" path)
#endif
#ifndef ANY_PATH
#define ANY_PATH(path) ("/any/" path)
#endif
