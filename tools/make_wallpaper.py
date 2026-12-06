import numpy as np, sys
from PIL import Image

W, H, PX = int(sys.argv[1]), int(sys.argv[2]), float(sys.argv[3])
out = sys.argv[4]

class JRandom:
    M = (1 << 48) - 1
    def __init__(s, seed): s.seed = (seed ^ 0x5DEECE66D) & s.M
    def next(s, bits):
        s.seed = (s.seed * 0x5DEECE66D + 0xB) & s.M
        v = s.seed >> (48 - bits)
        return v
    def nextInt(s, n):
        if (n & -n) == n: return (n * s.next(31)) >> 31
        while True:
            bits = s.next(31); val = bits % n
            if bits - val + (n - 1) < (1 << 31): return val
    def nextFloat(s): return s.next(24) / float(1 << 24)

def hexc(v): return ((v >> 16) & 255, (v >> 8) & 255, v & 255)
CYAN, PINK, GOLD = hexc(0x00F5FF), hexc(0xFF00CC), hexc(0xFFD700)

# dégradé vertical
stops = [(0.0, hexc(0x020818)), (0.45, hexc(0x050B22)), (0.8, hexc(0x120A33)), (1.0, hexc(0x2A0B46))]
ys = np.linspace(0, 1, H)
img = np.zeros((H, W, 3), dtype=np.float64)
for ch in range(3):
    col = np.interp(ys, [s[0] for s in stops], [s[1][ch] for s in stops])
    img[:, :, ch] = col[:, None]

def radial(cx, cy, r, rgb, a0):
    global img
    yy, xx = np.mgrid[0:H, 0:W]
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / r
    a = np.clip(1 - d, 0, 1) * (a0 / 255.0)
    for ch in range(3):
        img[:, :, ch] = img[:, :, ch] * (1 - a) + rgb[ch] * a

radial(W * 0.78, H * 1.02, H * 0.55, PINK, 90)
radial(W * 0.1, H * 0.35, H * 0.45, CYAN, 34)

def blend_rect(x0, y0, x1, y1, rgb, a):
    global img
    xi0, yi0 = max(0, int(round(x0))), max(0, int(round(y0)))
    xi1, yi1 = min(W, max(int(round(x1)), int(round(x0)) + 1)), min(H, max(int(round(y1)), int(round(y0)) + 1))
    if xi1 <= xi0 or yi1 <= yi0: return
    al = a / 255.0
    for ch in range(3):
        img[yi0:yi1, xi0:xi1, ch] = img[yi0:yi1, xi0:xi1, ch] * (1 - al) + rgb[ch] * al

def blend_circle(cx, cy, r, rgb, a):
    global img
    x0, x1 = max(0, int(cx - r - 1)), min(W, int(cx + r + 2))
    y0, y1 = max(0, int(cy - r - 1)), min(H, int(cy + r + 2))
    if x1 <= x0 or y1 <= y0: return
    yy, xx = np.mgrid[y0:y1, x0:x1]
    d = np.sqrt((xx + 0.5 - cx) ** 2 + (yy + 0.5 - cy) ** 2)
    cov = np.clip(r - d + 0.5, 0, 1) * (a / 255.0)
    for ch in range(3):
        img[y0:y1, x0:x1, ch] = img[y0:y1, x0:x1, ch] * (1 - cov) + rgb[ch] * cov

rnd = JRandom(1917)
cols = [(255, 255, 255), CYAN, GOLD, PINK]
for _ in range(110):
    x = rnd.nextFloat() * W; y = rnd.nextFloat() * H
    a = 70 + rnd.nextInt(150)
    c = cols[rnd.nextInt(len(cols))]
    s = PX * (1 + rnd.nextInt(2))
    blend_rect(x, y, x + s, y + s, c, a)
for i in range(9):
    x = rnd.nextFloat() * W; y = rnd.nextFloat() * H * 0.9
    r = PX * (5 + rnd.nextInt(6))
    col = GOLD if i % 3 == 0 else (CYAN if i % 3 == 1 else (255, 255, 255))
    blend_circle(x, y, r * 1.6, col, 40)
    blend_rect(x - r, y - PX / 2, x + r, y + PX / 2, col, 230)
    blend_rect(x - PX / 2, y - r, x + PX / 2, y + r, col, 230)
    blend_rect(x - PX, y - PX, x + PX, y + PX, col, 230)
step = PX * 3
y = 0.0
while y < H:
    blend_rect(0, y, W, y + PX, (0, 0, 0), 20)
    y += step
Image.fromarray(np.clip(img + 0.5, 0, 255).astype(np.uint8)).save(out, quality=95) if out.endswith('.jpg') else Image.fromarray(np.clip(img + 0.5, 0, 255).astype(np.uint8)).save(out)
