import os; exec(open('/tmp/ta/run.py').read().split("print('giay'")[0])
import subprocess, collections
Q=glob.glob('/tmp/models/*qwen3*/test_wavs/')[0]; SV=glob.glob('/tmp/ta/*sense*/test_wavs/')[0]
F=[('ja',p) for p in J+glob.glob('/tmp/models/*haas*/test_wavs/*.wav')+[SV+'ja.wav',Q+'ja1.wav']+glob.glob('/tmp/models/*tiny-ja*/test_wavs/*.wav')]
F+=[('vi',p) for p in glob.glob('/tmp/ta/*zipformer-vi*/test_wavs/*.wav')+glob.glob('/tmp/models/*base-vi*/test_wavs/*.wav')]
F+=[('ko',SV+'ko.wav')]+[('ko',p) for p in glob.glob('/tmp/models/*ko*/test_wavs/*.wav')]+[('zh',SV+'zh.wav'),('en',SV+'en.wav'),('en',Q+'noise1-en.wav'),('ru',Q+'ru1.wav')]+[('zh',p) for p in glob.glob('/tmp/models/*base-zh*/test_wavs/*.wav')]
res=collections.defaultdict(lambda:[0,0]); bad=[]; ms=[]
for cond in ('sach','on5'):
  for win in (2,4,99):
    fs=[];lab=[]
    for k,(l,p) in enumerate(F):
        x=rd(p)
        if cond=='on5': x=noisy(x,5)
        s=int(win*16000)
        for i in range(0,max(1,len(x)-s//2),s):
            y=x[i:i+s]
            if win<99 and len(y)<s*0.7: continue
            f=f'/tmp/ta/w{len(fs)}.f32'; y.astype('float32').tofile(f); fs.append(f); lab.append(l)
    o=subprocess.run(['./d2']+fs,capture_output=True,text=True).stdout.strip().split('\n')
    for l,r in zip(lab,o):
        r=r.split('\t'); res[cond,win][1]+=1; res[cond,win][0]+= r[2]==l; ms.append(float(r[4]))
        if r[2]!=l: bad.append((cond,win,l,r[2],r[3]))
print({k:f'{a}/{b}' for k,(a,b) in res.items()}); print('ms trung binh',np.mean(ms)); print(bad[:30]); print(len(F),'file')
# giả lập: 3 câu liền của một phim, cộng điểm tin cậy
rng0=np.random.default_rng(7); by=collections.defaultdict(list)
import itertools
for cond in ('sach','on5'):
    fs=[];lab=[]
    for l,p in F:
        x=rd(p); x=noisy(x,5) if cond=='on5' else x
        for w in (2.5,4):
            s=int(w*16000)
            for i in range(0,max(1,len(x)-s+1),s):
                f=f'/tmp/ta/w{len(fs)}.f32'; x[i:i+s].astype('float32').tofile(f); fs.append(f); lab.append(l)
    o=[r.split('\t') for r in subprocess.run(['./d2']+fs,capture_output=True,text=True).stdout.strip().split('\n')]
    pool=collections.defaultdict(list)
    for l,r in zip(lab,o): pool[l].append((r[2],float(r[4-1])))
    for need in (1.5,2.0,2.5):
        ok=n=0;used=[]; wrong=collections.Counter()
        for l,v in pool.items():
            if len(v)<4: continue
            for t in range(400):
                sc=collections.Counter(); k=0; pick=None
                while True:
                    g,p=v[rng0.integers(len(v))]; sc[g]+=p; k+=1
                    top,best=sc.most_common(1)[0]
                    if k>=3 and best>=need and best>=0.7*sum(sc.values()) or k>=12: break
                n+=1; ok+=top==l; used.append(k); wrong[l,top]+=top!=l
        print(cond,'can',need,'dung',f'{100*ok/n:.2f}%','so cau tb',round(np.mean(used),1),'max',max(used),[x for x in wrong.items() if x[1]][:4])
