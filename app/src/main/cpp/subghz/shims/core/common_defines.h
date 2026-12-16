#pragma once
#include <stddef.h>
#define UNUSED(X) (void)(X)
#define COUNT_OF(x) (sizeof(x) / sizeof(x[0]))
#define FURI_WARN_UNUSED __attribute__((warn_unused_result))
#define FURI_DEPRECATED
#define FURI_PACKED __attribute__((packed))
#ifndef MAX
#define MAX(a,b) ((a)>(b)?(a):(b))
#endif
#ifndef MIN
#define MIN(a,b) ((a)<(b)?(a):(b))
#endif
#ifndef CLAMP
#define CLAMP(x,u,l) ((x)>(u)?(u):((x)<(l)?(l):(x)))
#endif
#define _ATTRIBUTE(x) __attribute__(x)
