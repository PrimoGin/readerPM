# Mã đầu của chứng chỉ ký APK (phải là c7506ac4b341): python3 -I tools/cert.py a.apk
import struct,hashlib,sys
b=open(sys.argv[1],'rb').read(); e=b.rfind(b'PK\5\6'); cd=struct.unpack('<I',b[e+16:e+20])[0]
sz=struct.unpack('<Q',b[cd-24:cd-16])[0]; p=cd-sz; end=cd-24
u=lambda o:struct.unpack('<I',b[o:o+4])[0]
while p<end:
    n=struct.unpack('<Q',b[p:p+8])[0]; i=u(p+8)
    if i in(0x7109871a,0xf05368c0):
        o=p+12+4+4+4; o+=4+u(o); l=u(o+4); print(hex(i),hashlib.sha256(b[o+8:o+8+l]).hexdigest()[:12])
    p+=8+n
