#include <stdio.h>
#include <stdlib.h>
char* foxdecode_raw(const char* txt);
static char* slurpf(const char* p){ FILE* f=fopen(p,"rb"); if(!f)return NULL; fseek(f,0,SEEK_END); long n=ftell(f); fseek(f,0,SEEK_SET); char* b=calloc(1,n+1); fread(b,1,n,f); fclose(f); return b; }
int main(int argc,char**argv){ for(int i=1;i<argc;i++){ char* t=slurpf(argv[i]); if(!t)continue; char* r=foxdecode_raw(t); printf("%s | %s\n", argv[i], r); free(r); free(t);} return 0; }
