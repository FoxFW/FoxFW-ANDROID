#pragma once
#include <stdio.h>
#include <stdlib.h>
#define furi_check(...) do { if(!(M_FIRST_ARG(__VA_ARGS__))) { fprintf(stderr,"furi_check failed %s:%d\n",__FILE__,__LINE__); abort(); } } while(0)
#define M_FIRST_ARG(a, ...) a
#define furi_assert(...) furi_check(__VA_ARGS__)
#define furi_crash(...) do { fprintf(stderr,"furi_crash %s:%d\n",__FILE__,__LINE__); abort(); } while(0)
#define furi_halt(...) abort()
