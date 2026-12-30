s=open('/tmp/ta/run13.py').read(); exec(s.split("for nm,W in")[0])
import json
G=[]
for nm,W in (('hoi thoai',D),('mot nguoi',M)):
    for k,(w,x) in enumerate(W):
        for a,b in vad(x,15): i=len(G); x[max(0,a-PAD):b+PAD].tofile(f'tc/{i}.f32'); G.append((nm,k,w))
json.dump(G,open('tc/g.json','w'))
