exec(open('/tmp/ta/run.py').read().split("print('giay'")[0])
import subprocess
exec("def tiny"+open('/tmp/ta/run.py').read().split("def tiny")[1].split("for k,X in")[0])
T=lambda o:[''.join(w['text'] for w in q) for q in o]
o,_=tiny(sets['on10']); print('on10'); [print('  ',x) for x in T(o)]
# 5 noise seeds, whole CER
N=sum(len(norm(ref[a])) for a in names)
c=lambda h:100*sum(ed(norm(ref[a]),norm(b)) for a,b in zip(names,h))/N
rs=sense(); rh=haas()
for db in (15,10,5):
    R={'tiny':[],'sense':[],'haas':[]}
    for s in range(6):
        rng=np.random.default_rng(100+s); X=[noisy(x,db) for x in sets['sach']]
        R['tiny'].append(c(T(tiny(X)[0]))); R['sense'].append(c([go(rs,x) for x in X])); R['haas'].append(c([go(rh,x) for x in X]))
    print(db,{k:(round(np.mean(v),1),round(min(v),1),round(max(v),1)) for k,v in R.items()})
print('ten rieng'); 
for ctx in ('','ヤンバルクイナ'): print('  ',ctx or '(khong)',T(tiny([sets['sach'][2]],ctx=ctx)[0]))
V=glob.glob('/tmp/ta/*zipformer-vi*/')[0]
rv=so.OfflineRecognizer.from_transducer(encoder=g(V,'encoder*'),decoder=g(V,'decoder*'),joiner=g(V,'joiner*'),tokens=V+'tokens.txt',num_threads=2)
W=[rd(p) for p in sorted(glob.glob(V+'test_wavs/*.wav'))+glob.glob('/tmp/models/*base-vi*/test_wavs/0.wav')]
o,e=tiny(W,'vi'); print(e)
t=time.time(); z=[go(rv,x) for x in W]; print('zip rtf',(time.time()-t)*16000/sum(map(len,W)))
for a,b in zip(z,o): print(' Z',a); print(' T',' '.join(w['text'] for w in b))
