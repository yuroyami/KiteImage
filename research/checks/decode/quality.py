import sys, struct, math
from PIL import Image, ImageChops, ImageStat
A,O=sys.argv[1],sys.argv[2]
src=Image.open(A+'/normal.jpg').convert('RGB')
def psnr(a,b):
    d=ImageChops.difference(a,b); ms=sum(x*x for x in ImageStat.Stat(d).rms)/3
    return 99.0 if ms==0 else 10*math.log10(255*255/ms)
out={n:Image.open(f'{O}/{n}.png').convert('RGB') for n in ('coil','linear','mipmap','mitchell')}
size=out['coil'].size; print('source',src.size,'output',size)
for rn,r in (('area average',Image.BOX),('Lanczos',Image.LANCZOS)):
    ref=src.resize(size,r); print(rn,{n:round(psnr(i,ref),1) for n,i in out.items()})
for i in (1,6):
    b=open(f'{A}/exif/{i}.png','rb').read(); p=8; ch=[]
    while p<len(b):
        n,t=struct.unpack('>I4s',b[p:p+8]); ch.append((t.decode(),n)); 
        if t==b'eXIf': print('eXIf bytes',b[p+8:p+8+min(n,40)].hex())
        p+=12+n
    seen=[]; [seen.append(c[0]) for c in ch if c[0] not in seen]; print(f'exif/{i}.png chunks',seen)
