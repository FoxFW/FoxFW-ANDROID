#pragma once
#include <stdint.h>
typedef struct {
    const char* appid;
    uint16_t ep_api_version;
    const void* entry_point;
} FlipperAppPluginDescriptor;
