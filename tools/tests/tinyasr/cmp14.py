import sys,re,json; s=open('/tmp/ta/run.py').read(); exec(s.split("rng=")[0])
G=json.load(open('tc/g.json')); H={}
for l in open('tc/out.txt',encoding='utf8'):
    f=l.rstrip('\n').split('\t')
    if f[0] in 'PW':
        nm,k,w=G[int(f[1])]; H.setdefault((nm,k),[w,'']); H[(nm,k)][1]+=norm(re.sub(r'\[[\d.-]+\]','',f[2]))
    else: print(l.strip())
for nm in ('hoi thoai','mot nguoi'):
    z=[v for q,v in H.items() if q[0]==nm]; N=sum(len(a) for a,_ in z); print(nm,'chu',sum(len(b) for _,b in z),'/',N,'sai %.1f%%'%(100*sum(ed(a,b) for a,b in z)/N))
