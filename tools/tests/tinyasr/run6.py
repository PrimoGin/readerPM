src=open('/tmp/ta/run.py').read()
exec(src.split("print('giay'")[0]); import subprocess
exec("def tiny"+src.split("def tiny")[1].split("for k,X in")[0].replace("/tmp/ta/t'","/tmp/ta/tp'")); os.environ['TV']='0'
nano=so.OfflineRecognizer.from_cohere_transcribe(encoder='nano/cohere-nano-encoder.int8.onnx',decoder='nano/cohere-nano-decoder.int8.onnx',tokens='nano/cohere-nano-tokens.txt',num_threads=2,language='ja',use_itn=True)
def one(x):
    s=nano.create_stream()
    try: s.set_option('language','ja'); s.set_option('use_itn','1')
    except Exception as e: pass
    s.accept_waveform(16000,x); nano.decode_stream(s); return s.result.text
def hear(x):
    t=one(x); u=one(np.concatenate([x,np.zeros(len(x)+48000,'float32')]))
    return u if len(u)>len(t) else t
N=sum(len(norm(ref[a])) for a in names); c=lambda h:100*sum(ed(norm(ref[a]),norm(b)) for a,b in zip(names,h))/N
T=lambda o:[''.join(w['text'] for w in q) for q in o]
t=time.time(); h=[one(x) for x in sets['sach']]; dt=time.time()-t
for x in h: print('  ',x)
print('nano rtf %.3f'%(dt/(sum(map(len,sets['sach']))/16000)))
for db in (99,15,10,5):
    A=[];B=[]
    for s in range(4 if db<99 else 1):
        rng=np.random.default_rng(100+s); X=[noisy(x,db) if db<99 else x for x in sets['sach']]
        A.append(c([hear(x) for x in X])); B.append(c(T(tiny(X)[0])))
    print(db,'nano %.1f (max %.1f)'%(np.mean(A),max(A)),'tiny %.1f (max %.1f)'%(np.mean(B),max(B)))
import resource; print('RAM MB ca hai',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss//1024)
