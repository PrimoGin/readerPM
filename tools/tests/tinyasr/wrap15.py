import onnx,sys
from onnx import helper as h,numpy_helper as nh
import numpy as np
d='/tmp/models/h15int8/sherpa-onnx-nemo-haas-ja-v1.5-int8/'
for k,n in ((0,'verbatim'),(1,'intended')):
    m=onnx.load(d+'decoder.int8.onnx'); g=m.graph
    i=[x for x in g.input if x.name=='mode'][0]; g.input.remove(i)
    g.initializer.append(nh.from_array(np.array(0,'int32'),'m_zero')); g.initializer.append(nh.from_array(np.array(k,'int32'),'m_k'))
    g.node.insert(0,h.make_node('Add',['m_mul','m_k'],['mode'],name='m_add')); g.node.insert(0,h.make_node('Mul',['target_length','m_zero'],['m_mul'],name='m_mul_n'))
    onnx.checker.check_model(m); onnx.save(m,f'/tmp/ta/h15dec_{n}.onnx')
