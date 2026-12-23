"""Bọc Cohere Transcribe 2.0 Nano (bản int8 chính chủ của k2-fsa) để sherpa-onnx 2.0.4 đọc được.
python wrap_cohere_nano.py <thư mục gốc> <thư mục ra>
Runtime 2.0.4: gửi 9 mã mở đầu, cache = [lớp,1,heads,seq,hidden/heads]. Nano: 6 mã, cache [4,1,4,1024,128], hidden 1024.
- cache khai là [4,1,8,512,128] (cùng số phần tử), đổi hình ở lối vào/ra; offset sau câu mở đầu trừ 3.
- use_itn=False nghĩa là TỰ NHẬN TIẾNG (Nano bỏ qua itn)."""
import sys,shutil,onnx
from onnx import helper as h, TensorProto as T, numpy_helper as nh
import numpy as np
src,dst=sys.argv[1:3]
sym={}
for l in open(src+'/tokens.txt',encoding='utf-8'):
  a,b=l.rstrip('\n').rsplit(' ',1);sym[a]=int(b)
for t in('<|noitn|>','<|itn|>','<|unklang|>','<|startofcontext|>','<|vi|>','<|emo:undefined|>'): print(t,sym.get(t))
E=onnx.load(src+'/cohere-encoder.int8.onnx')
d=E.graph.output[0].type.tensor_type.shape.dim[3];d.ClearField('dim_param');d.dim_value=1024
onnx.save(E,dst+'/cohere-nano-encoder.int8.onnx')
D=onnx.load(src+'/cohere-decoder.int8.onnx');g=D.graph
i64=lambda n,v:nh.from_array(np.array(v,dtype=np.int64),n)
g.initializer.extend([i64('w_one',[1]),i64('w_three',3),i64('w_zero',0),i64('w_ax',[1]),i64('w_noitn',sym['<|noitn|>']),i64('w_unk',[[sym['<|unklang|>']]]),
  i64('w_i3',[3]),i64('w_i6',[6]),i64('w_head',[[13764,7,4,5,221]]),i64('w_in',[4,1,4,1024,128]),i64('w_out',[4,1,8,512,128])])
def ren(old,new):
  for n in g.node:
    for f in(n.input,n.output):
      for i,x in enumerate(f):
        if x==old:f[i]=new
    for a in n.attribute:
      assert not a.HasField('g') or all(old not in m.input for m in a.g.node)
K=['in_n_layer_self_k_cache','in_n_layer_self_v_cache'];O=['out_n_layer_self_k_cache','out_n_layer_self_v_cache']
pre=[];post=[]
for x in['tokens','offset']+K: ren(x,x+'_m')
for x in K: pre.append(h.make_node('Reshape',[x,'w_in'],[x+'_m']))
for x in O: ren(x,x+'_m');post.append(h.make_node('Reshape',[x+'_m','w_out'],[x]))
pre+=[h.make_node('Sub',['offset','w_three'],['w_o']),h.make_node('Max',['w_o','w_zero'],['offset_m']),
 h.make_node('Shape',['tokens'],['w_s']),h.make_node('Gather',['w_s','w_ax'],['w_n'],axis=0),h.make_node('Greater',['w_n','w_one'],['w_c'])]
o=lambda n:h.make_tensor_value_info(n,T.INT64,[1,None])
then=h.make_graph([h.make_node('Gather',['tokens','w_i3'],['t_l'],axis=1),h.make_node('Gather',['tokens','w_i6'],['t_i'],axis=1),
 h.make_node('Equal',['t_i','w_noitn'],['t_e']),h.make_node('Where',['t_e','w_unk','t_l'],['t_g']),h.make_node('Concat',['w_head','t_g'],['t_out'],axis=1)],'mo_dau',[],[o('t_out')])
els=h.make_graph([h.make_node('Identity',['tokens'],['e_out'])],'tiep',[],[o('e_out')])
pre.append(h.make_node('If',['w_c'],['tokens_m'],then_branch=then,else_branch=els))
nodes=pre+list(g.node)+post;del g.node[:];g.node.extend(nodes)
for v in list(g.input)+list(g.output):
  if v.name in K+O:
    for i,n in((2,8),(3,512)): v.type.tensor_type.shape.dim[i].ClearField('dim_param');v.type.tensor_type.shape.dim[i].dim_value=n
del g.value_info[:]
onnx.checker.check_model(D);onnx.save(D,dst+'/cohere-nano-decoder.int8.onnx');shutil.copy(src+'/tokens.txt',dst+'/tokens.txt')
