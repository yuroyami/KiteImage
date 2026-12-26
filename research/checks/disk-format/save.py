"""Writes the small copies as files, for the JVM test. Usage: python3 -I save.py <images> <out>"""
import sys, os
from PIL import Image
root, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True)
B = Image.Resampling.BOX
fjord = Image.open(f'{root}/fjord12-base.jpg').convert('RGB'); icon = Image.open(f'{root}/icon-alpha.png').convert('RGBA'); flower = Image.open(f'{root}/flower-alpha.png').convert('RGBA')
sets = {'grid': fjord.resize((400, 300), B), 'wide': fjord.resize((1080, 810), B), 'sticker': icon.resize((250, 250), B), 'cutout': flower.resize((400, 267), B)}
for name, im in sets.items():
    if im.mode == 'RGB': im.save(f'{out}/{name}-q90.jpg', quality=90, subsampling=2)
    for q in (80, 90): im.save(f'{out}/{name}-q{q}.webp', quality=q, method=2)
    im.save(f'{out}/{name}-lossless.webp', lossless=True, quality=0, method=0)
    im.save(f'{out}/{name}.png', compress_level=1)
print(*sorted(os.listdir(out)))
