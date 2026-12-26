import sys, os
from PIL import Image
A=sys.argv[1]; O=sys.argv[2]; os.makedirs(O, exist_ok=True)
im=Image.new('L',(256,256)); im.putdata([255 if x%2 else 0 for y in range(256) for x in range(256)]); im.convert('RGB').save(O+'/stripes.png')
Image.new('RGB',(2000,1),(200,30,30)).save(O+'/thin.png')
def cut(src,dst,frac):
    b=open(src,'rb').read(); open(dst,'wb').write(b[:int(len(b)*frac)])
cut(A+'/normal.jpg',O+'/half.jpg',.5); cut(A+'/normal.png',O+'/half.png',.5); cut(A+'/lossy.webp',O+'/half.webp',.5)
b=bytearray(open(A+'/normal.png','rb').read()); b[len(b)//2]^=0xff; open(O+'/flipped.png','wb').write(b)
g=Image.linear_gradient('L').resize((4000,3000)).convert('RGB')
for o in (1,6):
    ex=Image.Exif(); ex[0x112]=o; g.save(O+f'/rot{o}.jpg',quality=80,exif=ex)
s=Image.linear_gradient('L').resize((64,48)).convert('RGB')
for ext,fmt in (('bmp','BMP'),('ico','ICO'),('tiff','TIFF'),('jp2','JPEG2000'),('ppm','PPM')):
    try: s.save(O+'/fmt.'+ext,fmt)
    except Exception as e: print(ext,e)
s.save(O+'/anim.png',save_all=True,append_images=[s.transpose(Image.FLIP_LEFT_RIGHT)],duration=100,loop=0)
try: s.save(O+'/anim.avif',save_all=True,append_images=[s.transpose(Image.FLIP_LEFT_RIGHT)],duration=100)
except Exception as e: print('avif',e)
print(sorted((f,os.path.getsize(O+'/'+f)) for f in os.listdir(O)))
