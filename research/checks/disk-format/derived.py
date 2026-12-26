"""Which file format fits a small finished copy on disk?
Encodes reduced pictures in several formats, then times "file bytes -> RGBA pixels" with the C libraries that phones use
(libjpeg-turbo and libwebp through Pillow, zlib, LZ4, Zstandard). One thread, median of many runs.
Usage: python3 -I derived.py <images dir> [--site DIR with lz4/zstandard/qoi wheels]"""
import sys, io, time, statistics, zlib
if '--site' in sys.argv: sys.path.insert(0, sys.argv[sys.argv.index('--site') + 1])
import numpy as np
from PIL import Image, features
try: import lz4.block as lz4b, lz4.frame
except ImportError: lz4b = None
try: import zstandard as zstd
except ImportError: zstd = None
try: import qoi
except ImportError: qoi = None

root = sys.argv[1]
def med(fn, budget=0.6, least=7):
    fn(); fn()
    ts, end = [], time.perf_counter() + budget
    while len(ts) < least or (time.perf_counter() < end and len(ts) < 400):
        t = time.perf_counter(); fn(); ts.append((time.perf_counter() - t) * 1000)
    return statistics.median(ts)

def psnr(a, b):
    a = a.astype(np.float64); b = b.astype(np.float64)
    mse = np.mean((a - b) ** 2)
    return 99.0 if mse == 0 else 10 * np.log10(255 * 255 / mse)

def premul(rgba):
    a = rgba[..., 3:4].astype(np.uint16)
    out = rgba.copy(); out[..., :3] = ((rgba[..., :3].astype(np.uint16) * a + 127) // 255).astype(np.uint8)
    return out

def formats(im):
    alpha = im.mode == 'RGBA'
    w, h = im.size
    rgba = np.asarray(im.convert('RGBA')); raw = premul(rgba).tobytes()
    def pil_dec(b): return lambda: Image.open(io.BytesIO(b)).load()
    def save(**kw):
        def f():
            o = io.BytesIO(); im.save(o, **kw); return o.getvalue()
        return f
    if not alpha:
        for q, sub in ((85, 2), (90, 2), (90, 0), (95, 0)):
            yield f'JPEG q{q} ' + ('4:2:0' if sub == 2 else '4:4:4'), save(format='JPEG', quality=q, subsampling=sub), pil_dec
    for q in (80, 90): yield f'WebP lossy q{q}', save(format='WEBP', quality=q, method=2), pil_dec
    yield 'WebP lossless, fast', save(format='WEBP', lossless=True, quality=0, method=0), pil_dec
    yield 'PNG, level 1', save(format='PNG', compress_level=1), pil_dec
    if qoi: yield 'QOI', (lambda: qoi.encode(np.ascontiguousarray(rgba if alpha else rgba[..., :3]))), (lambda b: (lambda: qoi.decode(b)))
    if lz4b: yield 'raw + LZ4', (lambda: lz4b.compress(raw)), (lambda b: (lambda: lz4b.decompress(b)))
    if zstd: yield 'raw + Zstandard 1', (lambda: zstd.ZstdCompressor(level=1).compress(raw)), (lambda b: (lambda: zstd.ZstdDecompressor().decompress(b)))
    yield 'raw + deflate 1', (lambda: zlib.compress(raw, 1)), (lambda b: (lambda: zlib.decompress(b)))
    yield 'raw', (lambda: raw), (lambda b: (lambda: bytearray(b)))

def table(title, im):
    w, h = im.size
    print(f'\n## {title}: {w} x {h}, {im.mode}, {w*h*4/1024:.0f} KB of pixels')
    print('| Format | KB | Decode ms | Encode ms | dB |\n|---|---|---|---|---|')
    src = np.asarray(im.convert('RGBA'))
    for name, enc, dec in formats(im):
        b = enc(); e = med(enc, 0.3, 5); d = med(dec(b))
        if name.startswith(('JPEG', 'WebP lossy')):
            back = np.asarray(Image.open(io.BytesIO(b)).convert('RGBA'))
            m = src[..., 3] > 0
            db = f'{psnr(src[..., :3][m], back[..., :3][m]):.1f}'
        else: db = 'exact'
        print(f'| {name} | {len(b)/1024:.0f} | {d:.2f} | {e:.1f} | {db} |', flush=True)

def reduced_original(path, w):
    """What the copy replaces: open the original and make the same small picture."""
    data = open(path, 'rb').read()
    def f():
        im = Image.open(io.BytesIO(data))
        t = (w, round(w * im.height / im.width))
        im.draft('RGB', (t[0], t[1]))                       # JPEG: 1/2, 1/4, 1/8 inside the decoder
        return im.convert('RGB').resize(t, Image.Resampling.BOX, reducing_gap=None)
    return f

print('Pillow', Image.__version__, 'libjpeg-turbo', features.version('libjpeg_turbo'), 'webp', features.version('webp'),
      'lz4', bool(lz4b), 'zstd', bool(zstd), 'qoi', bool(qoi))
photo = Image.open(f'{root}/fjord12-base.jpg').convert('RGB'); forest = Image.open(f'{root}/forest12-base.jpg').convert('RGB')
def small(im, w, h): return im.resize((w, h), Image.Resampling.BOX)
print('\n## The original instead of a copy (time to the small picture, C libraries)')
for name in ('fjord12-base.jpg', 'fjord12-prog.jpg', 'fjord12-lossy.webp'):
    for w in (400, 1080): print(f'| {name} | {w} px wide | {med(reduced_original(f"{root}/{name}", w), 1.0, 5):.1f} ms |', flush=True)
table('Photo in a grid (fjord)', small(photo, 400, 300))
table('Photo in a grid (forest)', small(forest, 400, 300))
table('Photo, full width', small(photo, 1080, 810))
icon = Image.open(f'{root}/icon-alpha.png').convert('RGBA')
table('Sticker', icon.resize((250, 250), Image.Resampling.BOX))
flower = Image.open(f'{root}/flower-alpha.png').convert('RGBA')
table('Photo with transparency', flower.resize((400, 267), Image.Resampling.BOX))
screen = Image.open(f'{root}/screen-phone.png').convert('RGB')
table('Screenshot', screen.resize((400, 889), Image.Resampling.BOX))
