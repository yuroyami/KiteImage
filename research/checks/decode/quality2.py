import sys, math
from PIL import Image, ImageChops, ImageStat
def psnr(a,b):
    ms=sum(x*x for x in ImageStat.Stat(ImageChops.difference(a,b)).rms)/3
    return 99.0 if ms==0 else 10*math.log10(65025/ms)
for f,o in ((sys.argv[1]+'/normal.jpg',sys.argv[2]+'/q4'),(sys.argv[1]+'/large.jpg',sys.argv[2]+'/q13')):
    s=Image.open(f).convert('RGB'); out={n:Image.open(f'{o}/{n}.png').convert('RGB') for n in ('coil','linear','mipmap','mitchell')}
    z=out['coil'].size; ref=s.resize(z,Image.BOX); print(f.split('/')[-1],s.size,'->',z,'PSNR against area average',{n:round(psnr(i,ref),1) for n,i in out.items()})
    c=(z[0]//4,z[1]//4,z[0]//4+130,z[1]//4+130); sheet=Image.new('RGB',(3*400,390),'white')
    for k,i in enumerate((out['coil'],out['mipmap'],ref)): sheet.paste(i.crop(c).resize((390,390),Image.NEAREST),(k*400,0))
    sheet.save(o+'/sheet.png')
