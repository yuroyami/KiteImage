#!/usr/bin/env python3
"""A WebP, a PNG and a JPEG that say "turn me 90 degrees" (EXIF orientation 6). Usage: make-exif.py <images dir> <out dir>"""
import struct, sys, zlib
src, out = sys.argv[1], sys.argv[2]
tiff = b'II*\0' + struct.pack('<IHHHIHHI', 8, 1, 0x0112, 3, 1, 6, 0, 0)
png = open(f'{src}/icon-alpha.png', 'rb').read()
chunk = b'eXIf' + tiff
open(f'{out}/orientation6.png', 'wb').write(png[:33] + struct.pack('>I', len(tiff)) + chunk + struct.pack('>I', zlib.crc32(chunk)) + png[33:])
webp = open(f'{src}/fjord-1080-lossy.webp', 'rb').read()
assert webp[12:16] == b'VP8 ', webp[12:16]
vp8x = b'VP8X' + struct.pack('<I', 10) + bytes([8, 0, 0, 0]) + (1080 - 1).to_bytes(3, 'little') + (1350 - 1).to_bytes(3, 'little')
body = b'WEBP' + vp8x + webp[12:] + b'EXIF' + struct.pack('<I', len(tiff)) + tiff + (b'\0' if len(tiff) & 1 else b'')
open(f'{out}/orientation6.webp', 'wb').write(b'RIFF' + struct.pack('<I', len(body)) + body)
jpg = open(f'{src}/fjord-1080-base.jpg', 'rb').read()
app1 = b'Exif\0\0' + tiff
open(f'{out}/orientation6.jpg', 'wb').write(jpg[:2] + b'\xff\xe1' + struct.pack('>H', len(app1) + 2) + app1 + jpg[2:])
