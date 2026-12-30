# một bộ luật cho cả hai loại: nghe nguyên câu VÀ nghe mẩu, lấy mẩu khi nó dài hơn hẳn
s=open('/tmp/ta/run11.py').read(); exec(s.split("def lines(")[0])
v9=open('/tmp/ta/run9.py').read(); exec("def vad"+v9.split("def vad")[1].split("base=[")[0])
PAD=3200; D=[]
for o in seqs:
    x=np.concatenate([np.zeros(8000,'float32')]+o+[np.zeros(16000,'float32')]).astype('float32')
    D.append((''.join(norm(go(H8,p)) for p in o if np.abs(p).max()>0),x))
M=[]
def trim(x):
    i=np.where(np.abs(x)>0.02*np.abs(x).max())[0]; return x[i[0]:i[-1]+1]
bs=[trim(x) for x in sets['sach']]
for s_ in range(3):
    o=np.random.default_rng(700+s_).permutation(5)
    M.append((''.join(norm(ref[names[i]]) for i in o),np.concatenate([np.zeros(8000,'float32')]+[q for i in o for q in (bs[i],np.zeros(3000,'float32'))]+[np.zeros(16000,'float32')]).astype('float32')))
for nm,W in (('hội thoại',D),('một người',M)):
  for db in (99,12):
    globals()['rng']=np.random.default_rng(5); Y=[noisy(x,db) if db<99 else x for _,x in W]; NN=sum(len(w) for w,_ in W)
    L=[(k,x[max(0,a-PAD):b+PAD]) for k,x in enumerate(Y) for a,b in vad(x,15)]
    A=go2([x for _,x in L],'0'); P=[];ix=[]
    for i,(_,x) in enumerate(L):
        for p in pieces(x,1.2,3): P.append(p); ix.append(i)
    z=go2(P,'0'); C=['']*len(L)
    for i,t in zip(ix,z): C[i]+=t
    def rate(n,f):
        h=['']*len(W)
        for (k,_),t in zip(L,f): h[k]+=t
        print(f'{nm} db{db} {n:12} chữ {sum(map(len,h))}/{NN} sai {100*sum(ed(w,t) for (w,_),t in zip(W,h))/NN:.1f}%',flush=True)
    rate('nguyên câu',A); rate('mẩu',C)
    for g in (1.05,1.1,1.15,1.25): rate(f'chọn {g}',[c if len(c)>g*len(a) else a for a,c in zip(A,C)])
