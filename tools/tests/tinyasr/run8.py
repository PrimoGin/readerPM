src=open('/tmp/ta/run6.py').read()
exec(src.split("t=time.time(); h=[one(x)")[0])
H8=haas()
import glob
def cut(x,sec,seed):
    # cắt như bộ dò giọng khi quá dài: mẩu <= sec, điểm cắt đầu xê dịch
    s=int(sec*16000); first=int(s*(0.4+0.6*np.random.default_rng(seed).random())); p=[0,first]
    while p[-1]<len(x): p.append(p[-1]+s)
    P=[]
    for a,b in zip(p,p[1:]):
        b=min(b,len(x))
        if b-a>3200: P.append(x[max(0,a-3200):min(len(x),b+3200)])
    return P
def score(fn,sec,db,seeds=2):
    r=[]
    for s in range(seeds):
        rng_=np.random.default_rng(300+s); e=0
        globals()['rng']=rng_
        cuts=[cut(noisy(x,db) if db<99 else x,sec,s*10+i) for i,x in enumerate(sets['sach'])]
        flat=[p for c_ in cuts for p in c_]; o=fn(flat); k=0
        for nme,c_ in zip(names,cuts):
            t=''.join(o[k:k+len(c_)]); k+=len(c_); e+=ed(norm(ref[nme]),norm(t))
        r.append(100*e/N)
    return '%.1f'%np.mean(r)
fT=lambda X:T(tiny(X)[0]); fN=lambda X:[hear(x) for x in X]; fH=lambda X:[go(H8,x) for x in X]
for sec in (4,8,30):
    for db in (99,10):
        print('cat',sec,'giay','on' if db<99 else 'sach','| tiny',score(fT,sec,db),'| nano',score(fN,sec,db),'| haas',score(fH,sec,db),flush=True)
X=[p for i,x in enumerate(sets['sach'][:2]) for p in cut(x,4,i)]
for a,b in zip(fT(X),fN(X)): print(' T',a,'\n N',b)
