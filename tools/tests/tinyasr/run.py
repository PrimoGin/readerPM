import sherpa_onnx as so, soundfile as sf, numpy as np, glob, subprocess, json, time, re, unicodedata, os, sys
J=sorted(glob.glob('/tmp/jaw/*/test_wavs/*.wav')); ref={}
for l in open(glob.glob('/tmp/jaw/*/test_wavs/transcript.txt')[0],encoding='utf8'):
    if '.wav' in l: a,b=l.strip().split(' ',1); ref[a]=b
def rd(p):
    x,r=sf.read(p,dtype='float32'); x=x if x.ndim==1 else x.mean(1)
    if r!=16000:
        import math; n=int(len(x)*16000/r); x=np.interp(np.arange(n)*r/16000,np.arange(len(x)),x).astype('float32')
    return x
def norm(s):
    s=unicodedata.normalize('NFKC',s).lower(); return ''.join(c for c in s if unicodedata.category(c)[0] in 'LN')
def ed(a,b):
    d=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        p,d[0]=d[0],i
        for j,y in enumerate(b,1): p,d[j]=d[j],min(d[j]+1,d[j-1]+1,p+(x!=y))
    return d[-1]
rng=np.random.default_rng(1)
en=rd(glob.glob('/tmp/ta/*sense*/test_wavs/en.wav')[0]); 
def noisy(x,db):
    n=len(x); w=np.fft.rfft(rng.standard_normal(n)); f=np.maximum(np.fft.rfftfreq(n),1/n); k=np.fft.irfft(w/np.sqrt(f),n)
    return (x+k*np.sqrt((x**2).mean()/(k**2).mean()/10**(db/10))).astype('float32')
sets={'sach':[rd(p) for p in J]}; sets['on10']=[noisy(x,10) for x in sets['sach']]; sets['on5']=[noisy(x,5) for x in sets['sach']]
S=glob.glob('/tmp/ta/*sense*/')[0]; H=glob.glob('/tmp/models/*haas*/')[0]
g=lambda d,p: glob.glob(d+p)[0]
def sense(): return so.OfflineRecognizer.from_sense_voice(model=g(S,'model*.onnx'),tokens=S+'tokens.txt',num_threads=2,use_itn=True,language='ja')
def haas(): return so.OfflineRecognizer.from_transducer(encoder=g(H,'encoder*'),decoder=g(H,'decoder*'),joiner=g(H,'joiner*'),tokens=H+'tokens.txt',num_threads=2,model_type='nemo_transducer')
def go(rec,x):
    s=rec.create_stream(); s.accept_waveform(16000,x); rec.decode_stream(s); return s.result.text
names=[os.path.basename(p) for p in J]; secs=sum(map(len,sets['sach']))/16000
print('giay',secs)
def rep(n,k,h,t):
    e=sum(ed(norm(ref[a]),norm(b)) for a,b in zip(names,h)); N=sum(len(norm(ref[a])) for a in names)
    print(f'{n:8}{k:6} CER {100*e/N:5.1f}  rtf {t/secs:.3f}')
    if k=='sach': [print('   ',b) for b in h]
for n,mk in (('sense',sense),('haas',haas)):
    try: r=mk()
    except Exception as ex: print(n,ex); continue
    go(r,sets['sach'][0])
    for k,X in sets.items():
        t=time.time(); h=[go(r,x) for x in X]; rep(n,k,h,time.time()-t)
    del r
def tiny(X,lang='ja',ctx=''):
    fs=[]
    for i,x in enumerate(X): x.tofile(f'/tmp/ta/{i}.f32'); fs.append(f'/tmp/ta/{i}.f32')
    p=subprocess.run(['/tmp/ta/t',f'/tmp/ta/{lang}.tzf','/tmp/ta/vad.onnx',lang,'2',ctx]+fs,capture_output=True,text=True)
    out=[]; 
    for l in p.stdout.split('\n'):
        if l.startswith('F'): out.append([])
        elif l.startswith('P'): out[-1]+=json.loads(l[2:])
    return out,p.stderr
for k,X in sets.items():
    o,err=tiny(X); rep('tiny',k,[''.join(w['text'] for w in q) for q in o],float(re.search(r'time ([\d.]+)',err)[1])); 
    if k=='sach': print(err, o[0][:6])
