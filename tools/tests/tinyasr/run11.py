# hội thoại: các mẩu 1-4 s của nhiều người xen kẽ, gộp thành câu dài như app đưa cho TinyASR
src=open('/tmp/ta/run6.py').read(); exec(src.split("t=time.time(); h=[one(x)")[0])
H8=haas(); Q='/tmp/models/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/test_wavs/ja1.wav'; HH='/tmp/models/sherpa-onnx-nemo-haas-ja-v1.0-int8/test_wavs/'
cl=[rd(p) for p in J]+[rd(Q),rd(HH+'test_ja_1.wav'),rd(HH+'test_ja_2.wav'),rd('/tmp/ta/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17/test_wavs/ja.wav')]
def env(x):
    k=320; return np.array([np.sqrt((x[i:i+k*3]**2).mean()) for i in range(0,len(x)-k*3,k)])
def pieces(x,lo,hi):
    # cắt ở chỗ nhỏ tiếng nhất trong khoảng lo..hi giây
    e=env(x); p=0; o=[]
    while len(x)-p>hi*16000:
        a=int((p+lo*16000)/320); b=int((p+hi*16000)/320); j=a+int(np.argmin(e[a:b])); q=j*320+480; o.append(x[p:q]); p=q
    o.append(x[p:]); return o
turns=[]
for i,x in enumerate(cl): turns.append([(p/np.abs(p).max()*.3) for p in pieces(x,1.2,3.5) if len(p)>8000])
def go2(X,tv):
    os.environ['TV']=tv; return [norm(''.join(w['text'] for w in q)) for q in tiny(X)[0]]
seqs=[]
for s in range(6):
    r=np.random.default_rng(s); idx=[0]*len(turns); o=[]
    for _ in range(20):
        i=int(r.integers(len(turns)));
        if idx[i]<len(turns[i]): o.append(turns[i][idx[i]]*10**(-r.uniform(0,14)/20)); o.append(np.zeros(int(r.uniform(.05,.4)*16000),'float32')); idx[i]+=1
    seqs.append(o)
def lines(o,mx):
    L=[];c=[]
    for p in o:
        c.append(p)
        if sum(map(len,c))>mx*16000: L.append(np.concatenate(c).astype('float32')); c=[]
    if c: L.append(np.concatenate(c).astype('float32'))
    return L
for db in (99,12):
  for mx in (12,4):
    X=[noisy(l,db) if db<99 else l for o in seqs for l in lines(o,mx)]
    n=[norm(hear(x)) for x in X]; h=[norm(go(H8,x)) for x in X]; a=go2(X,'0'); b=go2(X,'0.5'); 
    P=[];ix=[]
    for k,x in enumerate(X):
        for p in pieces(x,2,4.5): P.append(p); ix.append(k)
    z=go2(P,'0'); c2=[''.join(z[i] for i in range(len(P)) if ix[i]==k) for k in range(len(X))]
    best=[v if len(v)>1.15*len(u) else u for u,v in zip(a,c2)]
    N_=sum(map(len,n)); er=lambda q:100*sum(ed(u,v) for u,v in zip(n,q))/N_
    print(f'db {db} dòng ~{mx}s ({len(X)}, TB {np.mean([len(x) for x in X])/16000:.0f}s) chữ: nano {N_} haas {sum(map(len,h))} | tiny hiện tại {sum(map(len,a))} (lệch nano {er(a):.0f}%) | bật dò giọng {sum(map(len,b))} ({er(b):.0f}%) | cắt nhỏ {sum(map(len,c2))} ({er(c2):.0f}%) | chọn dài hơn {sum(map(len,best))} ({er(best):.0f}%) | haas lệch {er(h):.0f}%',flush=True)
    if db==99 and mx==12: [print(' N',x,'\n T',y,'\n C',w) for x,y,w in list(zip(n,a,c2))[:3]]
