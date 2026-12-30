# vì sao TinyASR mất chữ ở câu dài: hai người to nhỏ khác nhau, nhỏ tiếng, vang, nhạc nền
src=open('/tmp/ta/run6.py').read(); exec(src.split("nano=so")[0])
c=lambda w,h:100*ed(w,h)/len(w)
def trim(x):
    i=np.where(np.abs(x)>0.02*np.abs(x).max())[0]; return x[i[0]:i[-1]+1]
b=[trim(x) for x in sets['sach']]; R=[norm(ref[a]) for a in names]
def mix(gains,gap=.3,order=(0,1,2,3,4)):
    p=[]
    for k,i in enumerate(order): p+=[b[i]*gains[k%len(gains)],np.zeros(int(gap*16000),'float32')]
    return np.concatenate(p).astype('float32')
def rev(x,t=.5):
    n=int(t*16000); r=np.random.default_rng(3); h=r.standard_normal(n)*np.exp(-6.9*np.arange(n)/n)*.08; h[0]=1
    return np.convolve(x,h)[:len(x)].astype('float32')
W=''.join(R); one=lambda x:norm(''.join(w['text'] for w in tiny([x])[0][0]))
def rep2(k,x):
    h=one(x); print(f'{k:34} dài {len(x)/16000:4.0f}s  sai {c(W,h):5.1f}  chữ {len(h)}/{len(W)}',flush=True)
db=lambda d:10**(d/20)
for d in (0,-10,-20,-30): rep2(f'tất cả {d} dB',mix([db(d)]))
for d in (-10,-15,-20,-25): rep2(f'xen kẽ to / {d} dB',mix([1,db(d)]))
for d in (-10,-20): rep2(f'xen kẽ {d} dB + ồn 15',noisy(mix([1,db(d)]),15))
rep2('vang',rev(mix([1]))); rep2('vang + xen kẽ -15',rev(mix([1,db(-15)]))); rep2('vang + ồn 10',noisy(rev(mix([1])),10)); rep2('ồn 5',noisy(mix([1]),5))
