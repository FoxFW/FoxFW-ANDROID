#pragma once
#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
typedef struct Storage Storage;
typedef struct File File;
typedef enum { FSAM_READ=1, FSAM_WRITE=2, FSAM_READ_WRITE=3 } FS_AccessMode;
typedef enum { FSOM_OPEN_EXISTING=1, FSOM_OPEN_ALWAYS=2, FSOM_OPEN_APPEND=4, FSOM_CREATE_NEW=8, FSOM_CREATE_ALWAYS=16 } FS_OpenMode;
typedef enum { FSE_OK } FS_Error;
