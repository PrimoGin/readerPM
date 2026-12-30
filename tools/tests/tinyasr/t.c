#include "/tmp/tinyasr/src/include/tinyasr.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <sys/resource.h>
static double now(){struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec+t.tv_nsec/1e9;}
/* t model vad lang threads ctx mode file.f32... ; prints "F name" then pieces */
int main(int c,char**v){char e[512]={0};double a=now();tinyasr_models*m=tinyasr_load_file(v[1],v[2],e,512);if(!m){puts(e);return 1;}
 fprintf(stderr,"load %.2f\n",now()-a);tinyasr_set_threads(m,atoi(v[4]));double T=0,A=0;
 for(int i=6;i<c;i++){FILE*f=fopen(v[i],"rb");fseek(f,0,2);size_t n=ftell(f)/4;rewind(f);float*p=malloc(n*4);if(fread(p,4,n,f)!=n)return 2;fclose(f);
  double s=now();tinyasr_file*x=tinyasr_file_new(m,v[3],0,e,512);if(!x){puts(e);return 1;}
  if(*v[5])tinyasr_file_set_context(x,v[5],0,0,0);
  printf("F\t%s\n",v[i]);const char*r;for(size_t k=0;k<n;k+=16000){tinyasr_file_push(x,p+k,n-k<16000?n-k:16000);while((r=tinyasr_file_next(x)))printf("P\t%s\n",r);}
  tinyasr_file_finish(x);while((r=tinyasr_file_next(x)))printf("P\t%s\n",r);tinyasr_file_free(x);T+=now()-s;A+=n/16000.0;free(p);}
 struct rusage u;getrusage(RUSAGE_SELF,&u);fprintf(stderr,"audio %.1f time %.2f rtf %.3f rss %ld MB\n",A,T,T/A,u.ru_maxrss/1024);}
