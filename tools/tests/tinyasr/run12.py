# cắt mẩu cho TinyASR, qua đúng bộ dò giọng của app; mốc: chữ của từng lượt nói nghe riêng bằng Haas-ja
s=open('/tmp/ta/run11.py').read(); exec(s.split("def lines(")[0])
v9=open('/tmp/ta/run9.py').read(); exec("def vad"+v9.split("def vad")[1].split("base=[")[0])
PAD=3200; W=[]
for k,o in enumerate(seqs):
    x=np.concatenate([np.zeros(8000,'float32')]+o+[np.zeros(16000,'float32')]).astype('float32')
    W.append((''.join(norm(go(H8,p)) for p in o if np.abs(p).max()>0 and len(p)>8000 or np.abs(p).max()>0),x))
NN=sum(len(w) for w,_ in W); print('chữ mốc',NN,'giây',sum(len(x) for _,x in W)/16000)
for db in (99,12):
    globals()['rng']=np.random.default_rng(5); Y=[noisy(x,db) if db<99 else x for _,x in W]
    for mx in (4,15):
        L=[(k,x[max(0,a-PAD):b+PAD]) for k,x in enumerate(Y) for a,b in vad(x,mx)]
        def rate(name,f):
            h=['']*len(W)
            for (k,_),t in zip(L,f): h[k]+=t
            print(f'db{db} vad{mx:2} {name:16} chữ {sum(map(len,h)):4} sai {100*sum(ed(w,t) for (w,_),t in zip(W,h))/NN:.1f}%',flush=True)
        A=go2([x for _,x in L],'0'); rate('nguyên câu',A)
        for lo,hi in ((1.2,3),(2,4.5),(3,6)):
            P=[];ix=[]
            for i,(_,x) in enumerate(L):
                for p in pieces(x,lo,hi): P.append(p); ix.append(i)
            z=go2(P,'0'); c2=['']*len(L)
            for i,t in zip(ix,z): c2[i]+=t
            rate(f'mẩu {lo}-{hi}',c2)
        if db==99: rate('nano',[norm(hear(x)) for _,x in L])
