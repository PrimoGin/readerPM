# đúng bộ dò giọng của app (makeVad): lời nói liền nhau, đổi giới hạn độ dài câu
src=open('/tmp/ta/run6.py').read()
exec(src.split("t=time.time(); h=[one(x)")[0])
import sys
H8=haas()
PAD=int(sys.argv[1])
def trim(x):
    i=np.where(np.abs(x)>0.02*np.abs(x).max())[0]; return x[i[0]:i[-1]+1]
def vad(x,mx):
    c=so.VadModelConfig(); s=c.silero_vad; s.model='/tmp/m/silero_vad.onnx'; s.threshold=.4; s.min_silence_duration=.5; s.min_speech_duration=.2; s.window_size=512; s.max_speech_duration=mx; c.sample_rate=16000
    v=so.VoiceActivityDetector(c,buffer_size_in_seconds=100); out=[]
    def dr():
        while not v.empty():
            q=v.front; a=q.start; b=a+len(q.samples); v.pop()
            if b-a>=3200: out.append((a,b))
    for i in range(0,len(x)-511,512): v.accept_waveform(x[i:i+512]); dr()
    v.flush(); dr(); return out
base=[trim(x) for x in sets['sach']]
fT=lambda X:T(tiny(X)[0]); fN=lambda X:[hear(x) for x in X]; fH=lambda X:[go(H8,x) for x in X]
for gap,db,mxs in ((.12,10,(15,)),(.35,99,(4,15)),(.35,10,(4,15))):
  if 1:
    W=[]
    for s in range(4):
        r=np.random.default_rng(700+s); o=r.permutation(5); parts=[]
        for i in o: parts+= [base[i],np.zeros(int(gap*16000),'float32')]
        x=np.concatenate([np.zeros(16000,'float32')]+parts+[np.zeros(16000,'float32')]).astype('float32')
        globals()['rng']=np.random.default_rng(900+s)
        W.append((''.join(norm(ref[names[i]]) for i in o),noisy(x,db) if db<99 else x))
    for mx in mxs:
        P=[];ix=[];L=[]
        for k,(t,x) in enumerate(W):
            for a,b in vad(x,mx): P.append(x[max(0,a-PAD):b+PAD]); ix.append(k); L.append((b-a)/16000)
        z=[]
        for f in (fT,fN,fH):
            h=f(P); e=0
            for k,(t,x) in enumerate(W): e+=ed(t,norm(''.join(h[i] for i in range(len(P)) if ix[i]==k)))
            z.append(100*e/sum(len(t) for t,_ in W))
        print(f'nghi {gap}s {"on10" if db<99 else "sach"} max {mx:2}s | cau {len(P):2} TB {np.mean(L):.1f} dai nhat {max(L):.1f} | tiny {z[0]:.1f} nano {z[1]:.1f} haas {z[2]:.1f}',flush=True)
