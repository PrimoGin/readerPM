s=open('/tmp/ta/run11.py').read(); exec(s.split("def lines(")[0])
v9=open('/tmp/ta/run9.py').read(); exec("def vad"+v9.split("def vad")[1].split("base=[")[0])
PAD=3200; B='/tmp/models/h15int%d/sherpa-onnx-nemo-haas-ja-v1.5-int%d/'
def h15(q,mode):
    d=B%(q,q); return so.OfflineRecognizer.from_transducer(encoder=d+f'encoder.int{q}.onnx',decoder=f'/tmp/ta/h15dec_{mode}.onnx',joiner=d+'joiner.int8.onnx',tokens=d+'tokens.txt',num_threads=2,model_type='nemo_transducer')
def loud(x): 
    p=np.abs(x).max(); return x*min(8,.7/p) if 1e-4<p<.25 else x
R={'haas1.0':H8}
for q,mo in ((8,'verbatim'),(8,'intended'),(4,'verbatim'),(4,'intended')):
    try: R[f'haas1.5 i{q} {mo}']=h15(q,mo)
    except Exception as e: print(q,mo,'loi',str(e)[:200])
F={k:(lambda x,r=r:norm(go(r,x))) for k,r in R.items()}; F['nano']=lambda x:norm(hear(x))
print('---- hội thoại ghép, qua bộ dò giọng; mốc = trung bình 3 bản chữ nghe riêng từng lượt (haas1.0, haas1.5, nano)')
W=[]
RF=['haas1.0','haas1.5 i8 verbatim','nano']
for o in seqs[:4]:
    x=np.concatenate([np.zeros(8000,'float32')]+o+[np.zeros(16000,'float32')]).astype('float32')
    W.append(({k:''.join(F[k](p) for p in o if np.abs(p).max()>0) for k in RF if k in F},x))
for mx in (15,4):
    L=[(k,x[max(0,a-PAD):b+PAD]) for k,(_,x) in enumerate(W) for a,b in vad(x,mx)]
    for n,f in F.items():
        if n not in (('haas1.5 i4 intended','haas1.5 i4 verbatim','nano') if mx==15 else ('haas1.5 i4 intended',)): continue
        h=['']*len(W)
        for k,x in L: h[k]+=f(loud(x) if 'haas' in n else x)
        c=[100*sum(ed(w[q],t) for (w,_),t in zip(W,h))/sum(len(w[q]) for w,_ in W) for q in W[0][0]]
        print(f'vad{mx:2} {n:22} chữ {sum(map(len,h))} lệch ',' '.join('%.1f'%v for v in c),' TB %.1f'%np.mean(c),flush=True)
