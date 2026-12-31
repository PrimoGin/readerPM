import json,glob,re,unicodedata as U,sys
import numpy as np
from num2words import num2words
D={}
for f in sorted(glob.glob('kq/**/kq-*.json',recursive=True)): D.setdefault(f[-7:-5],{}).update(json.load(open(f)))
KN='〇一二三四五六七八九'
def kan(m):
    s=m.group(); 
    if all(c in KN for c in s): return ''.join(str(KN.index(c)) for c in s)
    tot=cur=sec=0
    for c in s:
        if c in KN: cur=KN.index(c)
        elif c in '十百千': sec+=(cur or 1)*{'十':10,'百':100,'千':1000}[c]; cur=0
        else: tot+=(sec+cur)*{'万':10000,'億':10**8}[c]; sec=cur=0
    return str(tot+sec+cur)
def ja(t):
    t=U.normalize('NFKC',t).lower(); t=re.sub(r'(?<=\d),(?=\d)','',t); t=re.sub('[〇一二三四五六七八九十百千万億]+',kan,t); return list(re.sub(r'[\W_]+','',t))
TONE={}
for a,b in (('oa','òa óa ỏa õa ọa|oà oá oả oã oạ'),('oe','òe óe ỏe õe ọe|oè oé oẻ oẽ oẹ'),('uy','ùy úy ủy ũy ụy|uỳ uý uỷ uỹ uỵ')):
    x,y=b.split('|'); TONE.update(zip(y.split(),x.split()))
def vi(t):
    t=U.normalize('NFC',t).lower(); t=re.sub(r'(?<=\d)[.,](?=\d{3}\b)','',t)
    t=t.replace('%',' phần trăm ').replace('km/h','ki lô mét trên giờ')
    t=re.sub(r'\d+',lambda m:' '+num2words(int(m.group()),lang='vi')+' ',t); t=re.sub(r'[^\w\s]',' ',t)
    M={'nghìn':'ngàn','linh':'lẻ','mốt':'một','lăm':'năm','tư':'bốn','mươi':'mười','kilômét':'km','dạ':'dạ'}
    o=[]
    for w in t.split():
        for y,x in TONE.items():
            if w.endswith(y) and not (y.startswith('u') and w.startswith('qu')): w=w[:-2]+x
        o.append(M.get(w,w))
    return o
def ed(a,b):
    p=np.arange(len(b)+1)
    for i,x in enumerate(a):
        c=np.minimum(p[1:]+1,p[:-1]+np.array([x!=y for y in b],int)) if b else np.array([],int); q=np.empty_like(p); q[0]=i+1
        for j in range(len(b)): q[j+1]=min(c[j],q[j]+1)
        p=q
    return int(p[-1])
for l,d in D.items():
    N=ja if l=='ja' else vi; E=[]; S=[]
    for k in d:
        e,s=k.split('|'); E+=[e] if e not in E else []; S+=[s] if s not in S else []
    for s in S:
        print('\n##',l,s); ks=[e for e in E if e+'|'+s in d]; n0=min(len(d[e+'|'+s]['ref']) for e in ks)
        if 'không có' in s:
            for e in ks:
                q=d[e+'|'+s]; h=[N(x) for x in q['hyp']]; print(f'  {e:22} đoạn có chữ {sum(bool(x) for x in h)}/{len(h)}  tổng chữ {sum(map(len,h))}  rtf {q["rtf"]:.2f}', [x for x in q['hyp'] if x][:6])
            continue
        X={}
        for e in ks:
            q=d[e+'|'+s]; R=[N(x) for x in q['ref']]; H=[N(x) for x in q['hyp']]; er=np.array([ed(a,b) for a,b in zip(R,H)]); ln=np.array([len(a) for a in R]); X[e]=(er[:n0],ln[:n0])
            b=np.random.default_rng(0).integers(0,n0,(1000,n0)); c=100*er[:n0][b].sum(1)/ln[:n0][b].sum(1)
            print(f'  {e:22} {100*er[:n0].sum()/ln[:n0].sum():5.1f}%  [{np.percentile(c,2.5):.1f}–{np.percentile(c,97.5):.1f}] n={n0}   tất cả {100*er.sum()/ln.sum():5.1f}% n={len(R)}  dài {sum(map(len,H))/ln.sum():.2f}  rtf {q["rtf"]:.3f}')
json.dump(D,open('all.json','w'),ensure_ascii=False)
print('\n== ví dụ')
for l,d in D.items():
    for s in dict.fromkeys(k.split('|')[1] for k in d):
        if 'không có' in s: continue
        q={k.split('|')[0]:v for k,v in d.items() if k.endswith('|'+s)}
        for i in (3,11,19,27):
            v0=next(iter(q.values()))
            if i<len(v0['ref']):
                print(f'\n[{l} {s} #{i}] MỐC',v0['ref'][i][:160])
                for e,v in q.items():
                    if 'beam' not in e: print(f'   {e}: {v["hyp"][i][:160]}')
print('\n== lặp')
def loop(t):
    m=re.search(r'(.{1,12}?)\1{5,}',t); return bool(m)
for l,d in D.items():
    N=ja if l=='ja' else vi
    for k,q in d.items():
        if 'beam' in k: continue
        L=[loop(h) for h in q['hyp']]
        if 'không có' in k: print(k,'lặp',sum(L)); continue
        R=[N(x) for x in q['ref']];HH=[N(x) for x in q['hyp']]
        if l=='ja': HH=[N(re.sub(r'(.{1,12}?)\1{3,}',r'\1',x)) for x in q['hyp']]
        er=[ed(a,b) for a,b in zip(R,HH)]; print(f'{k}: đoạn lặp {sum(L)}; bỏ lặp còn {100*sum(er)/sum(map(len,R)):.1f}%; trống {sum(not h for h in HH)}')
k='Cohere Nano|hội thoại dồn 10-15 s'; q=D['ja'][k]
for i in range(45):
    if ed(ja(q['ref'][i]),ja(q['hyp'][i]))>.5*len(ja(q['ref'][i])): print('NANO',i,'%.1fs'%q['dur'][i],q['ref'][i][:110],'\n    =>',q['hyp'][i][:150])
