#include "/tmp/tinyasr/src/include/tinylid.h"
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
static void*rd(const char*p,size_t*n){FILE*f=fopen(p,"rb");fseek(f,0,2);*n=ftell(f);rewind(f);void*b=malloc(*n+1);if(fread(b,1,*n,f)!=*n)exit(2);fclose(f);return b;}
int main(int c,char**v){size_t n;void*b=rd("lid.bin",&n);TinylidModel*m=tinylid_load(b,n);if(!m)return 1;tinylid_set_threads(m,2);
for(int i=1;i<c;i++){float*x=rd(v[i],&n);char l[32];float p=0;struct timespec a,z;clock_gettime(CLOCK_MONOTONIC,&a);int r=tinylid_detect(m,x,n/4,"ja,vi,zh,ko,en,ru,uk",l,32,&p);clock_gettime(CLOCK_MONOTONIC,&z);
printf("%s\t%d\t%s\t%.2f\t%.0f\n",v[i],r,l,p,(z.tv_sec-a.tv_sec)*1e3+(z.tv_nsec-a.tv_nsec)/1e6);free(x);}}
