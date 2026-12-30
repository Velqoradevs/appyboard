"""Packs a film into one file of WebP pictures for Opening.kt: the count, their sizes, then the pictures (4-byte big-endian).
usage: python tools/pack_film.py FILM.mp4 OUT.bin   Needs ffmpeg and Pillow."""
import io, struct, subprocess, sys
from PIL import Image
SIDE, SKIP = 512, 5      # the first five pictures of the film are black
raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', sys.argv[1], '-vf', "crop=720:720,format=gbrp,"
    "geq=r='r(X,Y)*clip((360-hypot(X-360,Y-360))/60,0,1)':g='g(X,Y)*clip((360-hypot(X-360,Y-360))/60,0,1)':b='b(X,Y)*clip((360-hypot(X-360,Y-360))/60,0,1)',"
    f'scale={SIDE}:{SIDE}:flags=lanczos', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-'], capture_output=True, check=True).stdout
n = SIDE * SIDE * 3; out = []
for i in range(SKIP, len(raw) // n):
    b = io.BytesIO(); Image.frombytes('RGB', (SIDE, SIDE), raw[i * n:(i + 1) * n]).save(b, 'WEBP', quality=80, method=6); out.append(b.getvalue())
open(sys.argv[2], 'wb').write(struct.pack('>i', len(out)) + b''.join(struct.pack('>i', len(o)) for o in out) + b''.join(out))
print(len(out), 'pictures,', sum(map(len, out)) // 1024, 'KB')
