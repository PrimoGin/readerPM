import sys,os,io,json,time,gzip,subprocess,urllib.request,zipfile
import numpy as np, soundfile as sf, pandas as pd
eng,lang=sys.argv[1:3]; W='whisper' in eng
def get(u,p):
    if not os.path.exists(p): subprocess.run(['curl','-fsSL','--retry','4','-o',p,u],check=True)
    return p
def dec(b):
    x,r=sf.read(io.BytesIO(b),dtype='float32',always_2d=True); x=x.mean(1)
    if r!=16000:
        from scipy.signal import resample_poly
        from math import gcd
        g=gcd(r,16000); x=resample_poly(x,16000//g,r//g).astype('float32')
    return x
def pq(d,cfg='default',k=0):
    return pd.read_parquet(get(f'https://huggingface.co/api/datasets/{d}/parquet/{cfg}/test/{k}.parquet','d_%s_%d.pq'%(d.replace('/','_'),k)))
def pick(d,col,n,lo=1.5,hi=14,cfg='default',seed=1,skip=0):
    t=pq(d,cfg); o=[]
    for i in np.random.default_rng(seed).permutation(len(t))[skip:]:
        r=t.iloc[int(i)]; a=r['audio']; x=dec(a['bytes'])
        if lo*16000<=len(x)<=hi*16000 and str(r[col]).strip(): o.append((x,str(r[col])))
        if len(o)>=n: break
    return o
rng=np.random.default_rng(7)
def pink(n):
    f=np.fft.rfft(rng.standard_normal(n)); f/=np.sqrt(np.arange(len(f))+1); y=np.fft.irfft(f,n); return (y/y.std()).astype('float32')
def noisy(x,db,other):
    b=np.resize(other,len(x)); b=b/(b.std()+1e-6)*.6+pink(len(x))*.8
    return (x+b/b.std()*x.std()*10**(-db/20)).astype('float32')
sets={}
if lang=='ja':
    R=pick('japanese-asr/ja_asr.reazonspeech_test','transcription',150)
    sets['truyền hình']=R
    sets['truyền hình, ồn 10 dB']=[(noisy(x,10,R[(i+7)%len(R)][0]),t) for i,(x,t) in enumerate(R)]
    P=pick('japanese-asr/ja_asr.reazonspeech_test','transcription',260,lo=.8,hi=6,seed=2); G=[]; i=0
    while i<len(P) and len(G)<45:
        xs=[];ts=[];n=0;want=rng.uniform(9,14)*16000
        while i<len(P) and n<want:
            x,t=P[i]; i+=1; x=x/(np.abs(x).max()+1e-6)*.7*10**(-rng.uniform(0,14)/20); g=np.zeros(int(rng.uniform(.05,.4)*16000),'float32'); xs+=[x,g]; ts.append(t); n+=len(x)+len(g)
        G.append((np.concatenate(xs).astype('float32')[:15*16000*2],' '.join(ts)))
    sets['hội thoại dồn 10-15 s']=G
    z=zipfile.ZipFile(get('https://github.com/karolpiczak/ESC-50/archive/master.zip','esc.zip')); m=pd.read_csv(z.open('ESC-50-master/meta/esc50.csv'))
    S=[]
    for c in ('laughing','breathing','clapping','footsteps','rain','engine','door_wood_creaks','snoring','water_drops'):
        for f in m[m.category==c].filename[:6]: S.append((dec(z.read('ESC-50-master/audio/'+f)),''))
    S+=[((pink(5*16000)*.003).astype('float32'),'') for _ in range(4)]
    sets['không có tiếng nói']=S
else:
    n=60 if W else 200
    A=pick('google/fleurs','transcription',n,cfg='vi_vn',hi=20); sets['đọc tin (FLEURS)']=A
    sets['đọc tin, ồn 10 dB']=[(noisy(x,10,A[(i+7)%60][0]),t) for i,(x,t) in enumerate(A[:60])]
    sets['nói chuyện nghề (Tech)']=pick('g-group-ai-lab/vi-asr-tech-test','text',n)
    sets['nói chuyện học (Edu)']=pick('g-group-ai-lab/vi-asr-edu-test','text',n)
    sets['hội thoại (DataStudio)']=pick('DataStudio/Vietnamese_ASR_TestingData','label',n,hi=25)
    sets['giọng vùng miền (ViMD)']=pick('nguyendv02/ViMD_Dataset','text',n,hi=25)
for k,v in sets.items(): print(k,len(v),'%.0f s'%(sum(len(x) for x,_ in v)/16000),v[0][1][:60],flush=True)
P='https://github.com/PrimoGin/readerPM-Public-APK/releases/download/asr-models/'
def rel(a,l,d):
    os.makedirs(d,exist_ok=True); p=f'{d}/{l}'
    if a.endswith('.gz'): get(P+a,p+'.gz'); open(p,'wb').write(gzip.open(p+'.gz').read()); os.remove(p+'.gz')
    else: get(P+a,p)
    return p
def one(r,opt=None):
    def f(x):
        s=r.create_stream()
        if opt:
            for k,v in opt.items(): s.set_option(k,v)
        s.accept_waveform(16000,x); r.decode_stream(s); q=s.result
        try: n=len(q.tokens)
        except UnicodeDecodeError: n=-1       # nửa chữ trong một mã: gói Python không đọc được, Java thì được
        return q.text,n
    return f
H={}
if W:
    from faster_whisper import WhisperModel
    m=WhisperModel('large-v3-turbo' if 'turbo' in eng else 'large-v3',device='cpu',compute_type='int8',cpu_threads=4)
    def wf(x):
        s,_=m.transcribe(x,language=lang,beam_size=1,temperature=0.0,condition_on_previous_text=False,without_timestamps=True); return ''.join(q.text for q in s)
    H[eng]=wf
else:
    import sherpa_onnx as so
    if eng=='nano':
        r=so.OfflineRecognizer.from_cohere_transcribe(encoder=rel('cohere-nano-encoder.int8.onnx.gz','encoder.int8.onnx','nano'),decoder=rel('cohere-nano-decoder.int8.onnx.gz','decoder.int8.onnx','nano'),tokens=rel('cohere-nano-tokens.txt','tokens.txt','nano'),num_threads=4,language=lang,use_itn=True)
        f0=one(r,{'language':lang,'use_itn':'1'})
        def nf(x):
            t,n=f0(x)
            if n<0 or n>=len(x)*6//16000-1>0:
                u,_=f0(np.concatenate([x,np.zeros(len(x)+48000,'float32')])); t=u if len(u)>len(t)*(1.1 if n<0 else 1) else t
            return t
        H['Cohere Nano']=nf
    elif eng=='haas':
        d='haas'; a='haas-ja-v1.5-'
        rel(a+'encoder.int4.weights.gz','encoder.int4.weights',d)
        r=so.OfflineRecognizer.from_transducer(encoder=rel(a+'encoder.int4.onnx.gz','encoder.int4.onnx',d),decoder=rel(a+'decoder.int8.onnx','decoder.int8.onnx',d),joiner=rel(a+'joiner.int8.onnx','joiner.int8.onnx',d),tokens=rel('haas-ja-tokens.txt','tokens.txt',d),num_threads=4,model_type='nemo_transducer')
        f1=one(r)
        def hf(x):
            p=float(np.abs(x).max()); return f1(x*min(8,.5/p) if 1e-4<p<.25 else x)[0]
        def cuts(x,least,most):
            at=[0]; p=0
            while len(x)-p>most:
                c=range(p+least,min(p+most,len(x)-960),320); p=min(c,key=lambda i:float((x[i:i+960]**2).sum()))+480; at.append(p)
            return at+[len(x)]
        def by(l,m):
            def g(x):
                a=cuts(x,int(l*16000),int(m*16000)); return ' '.join(hf(x[i:j]) for i,j in zip(a,a[1:]) if j-i>1600)
            return g
        H['Haas-ja mẩu 1,2-3 s']=by(1.2,3); H['Haas-ja mẩu 3-6 s']=by(3,6)
        def ov(x):
            a=cuts(x,24000,64000); k=3200; return ' '.join(hf(np.concatenate([np.zeros(k,'float32'),x[i:j],np.zeros(k,'float32')])) for i,j in zip(a,a[1:]) if j-i>1600)
        H['Haas-ja mẩu 1,5-4 s, đệm im']=ov
    else:
        import onnx
        z={'encoder':rel('vi-zipformer-encoder.int8.onnx','encoder.onnx','zip'),'decoder':rel('vi-zipformer-decoder.onnx','decoder.onnx','zip'),'joiner':rel('vi-zipformer-joiner.int8.onnx','joiner.onnx','zip'),'tokens':rel('vi-zipformer-tokens.txt','tokens.txt','zip')}
        os.makedirs('bkai',exist_ok=True); B='https://huggingface.co/bkai-foundation-models/bkai-gipformer-rs/resolve/main/onnx-int8/'
        b={k:get(B+k+('.txt' if k=='tokens' else '.onnx'),f'bkai/{k}'+('.txt' if k=='tokens' else '.onnx')) for k in z}
        print('cùng bảng chữ:',open(z['tokens'],'rb').read()==open(b['tokens'],'rb').read()); print('bkai tokens',open(b['tokens']).read()[:80].replace('\n',' | '))
        for w,s in (('cũ',z),('bkai',b)):
            for k in ('encoder','decoder','joiner'):
                mo=onnx.load(s[k]); print(w,k,{p.key:p.value for p in mo.metadata_props},[i.name for i in mo.graph.input],[i.name for i in mo.graph.output],'opset',[(o.domain,o.version) for o in mo.opset_import],'ops',len({n.op_type for n in mo.graph.node}))
                if w=='bkai':
                    old={p.key:p.value for p in onnx.load(z[k]).metadata_props}; have={p.key for p in mo.metadata_props}
                    miss={q:v for q,v in old.items() if q not in have}
                    if miss:
                        for q,v in miss.items(): e=mo.metadata_props.add(); e.key=q; e.value=v
                        onnx.save(mo,s[k]); print('  thêm nhãn',miss)
        # TinyASR như trong app: nguồn đã sửa bộ dò giọng, một câu một lượt, 4 luồng
        import ctypes as C,re
        L=C.CDLL('./libtiny.so'); L.tinyasr_load_file.restype=C.c_void_p; L.tinyasr_load_file.argtypes=[C.c_char_p]*3+[C.c_size_t]
        L.tinyasr_set_threads.argtypes=[C.c_void_p,C.c_uint32]; L.tinyasr_file_new.restype=C.c_void_p; L.tinyasr_file_new.argtypes=[C.c_void_p,C.c_char_p,C.c_uint64,C.c_char_p,C.c_size_t]
        L.tinyasr_file_push.argtypes=[C.c_void_p,C.c_void_p,C.c_size_t]; L.tinyasr_file_finish.argtypes=[C.c_void_p]; L.tinyasr_file_next.restype=C.c_char_p; L.tinyasr_file_next.argtypes=[C.c_void_p]; L.tinyasr_file_free.argtypes=[C.c_void_p]
        er=C.create_string_buffer(256); tm=L.tinyasr_load_file(rel('tinyasr-vi.tzf.gz','asr.tzf','tiny').encode(),rel('tinyasr-silero_vad.onnx.gz','vad.onnx','tiny').encode(),er,256); assert tm,er.value
        L.tinyasr_set_threads(tm,4)
        def ty(x):
            x=np.ascontiguousarray(x,dtype='float32'); f=L.tinyasr_file_new(tm,b'vi',0,er,256); assert f,er.value
            L.tinyasr_file_push(f,x.ctypes.data,len(x)); L.tinyasr_file_finish(f); t=''
            while True:
                p=L.tinyasr_file_next(f)
                if p is None: break
                for w in json.loads(p.decode()): t+=('' if not t or w.get('join') else ' ')+w['text']
            L.tinyasr_file_free(f); return re.sub(r'([。！？!?])\s*\.(?!\.)',r'\1',t).strip()
        H['TinyASR']=ty
        for name,s in (('Zipformer cũ',z),('BKAI',b)):
            for me in ('greedy_search',):
                r=so.OfflineRecognizer.from_transducer(encoder=s['encoder'],decoder=s['decoder'],joiner=s['joiner'],tokens=s['tokens'],num_threads=4,decoding_method=me,max_active_paths=4)
                H[name+(' beam' if 'beam' in me else '')]=(lambda f:lambda x:f(x)[0])(one(r))
out={}
for h,f in H.items():
    for k,v in sets.items():
        t=time.time(); hy=[]
        for x,ref in v:
            try: hy.append(f(x).strip())
            except Exception as e: hy.append(''); print('LOI',h,k,str(e)[:200])
        dt=time.time()-t; d=sum(len(x) for x,_ in v)/16000
        out[h+'|'+k]={'rtf':dt/d,'dur':[len(x)/16000 for x,_ in v],'ref':[r for _,r in v],'hyp':hy}
        print(h,'|',k,'rtf %.3f'%(dt/d),'|',hy[0][:60],flush=True)
json.dump(out,open(f'kq/kq-{eng}-{lang}.json','w'),ensure_ascii=False)
