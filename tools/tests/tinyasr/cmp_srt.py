import re,glob,difflib
def load(k):
    f=glob.glob(f'./*{k}.srt')[0]; o=[]
    for b in re.split(r'\n\s*\n',open(f,encoding='utf-8-sig').read().strip()):
        l=b.strip().split('\n')
        if len(l)<3: continue
        t=[int(x) for x in re.findall(r'\d+',l[1])]; s=lambda a:(a[0]*3600+a[1]*60+a[2])+a[3]/1000
        o.append((s(t[:4]),s(t[4:]),''.join(l[2:])))
    return o
n=lambda t:re.sub(r'[\W_]+','',t)
N,T=load('coherenano.goc'),load('tinyasr.goc'); print(len(N),len(T))
def seg(L,a,b): return ''.join(n(x[2]) for x in L if a<=(x[0]+x[1])/2<b)
tot=[0,0]
for a in range(0,795,60):
    x,y=seg(N,a,a+60),seg(T,a,a+60); print(a//60,len(x),len(y),'%d%%'%(100*len(y)/max(1,len(x))))
E=549
x,y=seg(N,0,795),seg(T,0,795)
m=difflib.SequenceMatcher(None,x,y,autojunk=False); eq=sum(b.size for b in m.get_matching_blocks())
d=sum(i2-i1 for g,i1,i2,j1,j2 in m.get_opcodes() if g=='delete'); r=sum(i2-i1 for g,i1,i2,j1,j2 in m.get_opcodes() if g=='replace')
print('nano',len(x),'tiny',len(y),'trung',eq,'mat',d,'khac',r)
def runs(L):
    o=[]
    for a,b,t in L:
        if o and a-o[-1][1]<0.02: o[-1][1]=b; o[-1][2]+=n(t)
        else: o.append([a,b,n(t)])
    return o
rn=runs(N); rt=runs(T)
B={}
for a,b,t in rt:
    d=b-a; k='<4' if d<4 else '4-8' if d<8 else '8-15' if d<15 else '15+'
    u=''.join(n(q[2]) for q in N if a-.1<=(q[0]+q[1])/2<=b+.1); z=B.setdefault(k,[0,0,0]); z[0]+=1; z[1]+=len(u); z[2]+=len(t)
print(B)
