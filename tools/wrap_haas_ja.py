"""Haas-ja-v1.5's decoder has one more input ("mode": 0 verbatim, 1 intended) than sherpa-onnx 2.0.4 gives it.
Wires it to "intended" (no "um", no false starts: what a subtitle wants); weights unchanged.
Usage: wrap_haas_ja.py decoder.int8.onnx out.onnx   (onnx 1.24.0, protobuf 7.36.1: the CI checks the result's sha256)"""
import sys
import numpy as np
import onnx
from onnx import helper as h, numpy_helper as nh

m = onnx.load(sys.argv[1])
g = m.graph
g.input.remove([x for x in g.input if x.name == 'mode'][0])
g.initializer.append(nh.from_array(np.array(0, 'int32'), 'm_zero'))
g.initializer.append(nh.from_array(np.array(1, 'int32'), 'm_k'))
g.node.insert(0, h.make_node('Add', ['m_mul', 'm_k'], ['mode'], name='m_add'))
g.node.insert(0, h.make_node('Mul', ['target_length', 'm_zero'], ['m_mul'], name='m_mul_n'))
onnx.checker.check_model(m)
open(sys.argv[2], 'wb').write(m.SerializeToString(deterministic=True))
