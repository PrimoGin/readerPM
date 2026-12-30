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
    o=subprocess.run(['./d']+fs,capture_output=True,text=True).stdout.strip().split('\n')
    for l,r in zip(lab,o):
        r=r.split('\t'); res[cond,win][1]+=1; res[cond,win][0]+= r[2]==l; ms.append(float(r[4]))
        if r[2]!=l: bad.append((cond,win,l,r[2],r[3]))
print({k:f'{a}/{b}' for k,(a,b) in res.items()}); print('ms trung binh',np.mean(ms)); print(bad[:30]); print(len(F),'file')
