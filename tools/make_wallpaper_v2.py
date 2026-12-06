#!/usr/bin/env python3
"""Fond d'écran « Nuit hagridienne » (PNG, sans bandes) : python3 make_wall2.py LARGEUR HAUTEUR sortie.png"""
import sys, math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = int(sys.argv[1]), int(sys.argv[2]); out = sys.argv[3]
S = W / 1440.0
rng = np.random.default_rng(1917)
CYAN, PINK, GOLD, WHITE, PURPLE = (0, 245, 255), (255, 0, 204), (255, 215, 0), (255, 255, 255), (150, 70, 255)

def col(v): return np.array(v, dtype=np.float64) / 255.0
yy, xx = np.mgrid[0:H, 0:W].astype(np.float64)
u, v = xx / W, yy / H

# --- dégradé nuit
stops = [0.0, 0.40, 0.75, 1.0]
cols = [(2, 8, 24), (5, 12, 36), (20, 10, 52), (44, 11, 70)]
img = np.zeros((H, W, 3))
for ch in range(3):
    img[:, :, ch] = np.interp(v, stops, [c[ch] for c in cols]) / 255.0

def fbm(octaves=6, base=3, seed=0):
    r = np.random.default_rng(seed)
    tot = np.zeros((H, W)); amp = 1.0; norm = 0
    for o in range(octaves):
        n = base * 2 ** o
        g = r.random((n + 1, int(n * W / H) + 2)).astype(np.float32)
        im = Image.fromarray(g).resize((W, H), Image.BICUBIC)
        tot += amp * np.asarray(im, dtype=np.float64); norm += amp; amp *= 0.5
    t = tot / norm
    return np.clip((t - t.min()) / (t.max() - t.min()), 0, 1)

def blob(cx, cy, rx, ry):
    return np.exp(-(((u - cx) / rx) ** 2 + ((v - cy) / ry) ** 2))

def add(color, amount):
    global img
    img += col(color)[None, None, :] * amount[:, :, None]

# --- nébuleuses
n1, n2, n3 = fbm(6, 3, 11), fbm(6, 4, 22), fbm(5, 3, 33)
add(PINK, 0.42 * blob(0.85, 1.0, 0.65, 0.30) * (0.45 + 0.9 * n1) ** 2)
add(PURPLE, 0.20 * blob(0.15, 0.78, 0.55, 0.22) * (0.4 + n2) ** 2)
add(CYAN, 0.16 * blob(0.05, 0.28, 0.55, 0.20) * (0.35 + 1.0 * n3) ** 2)
add((40, 90, 255), 0.07 * blob(0.9, 0.18, 0.5, 0.18) * (0.4 + n2) ** 2)

# --- poussière d'étoiles (petites, douces)
dust = np.zeros((H, W, 3))
for _ in range(int(900 * S * S + 300)):
    x, y = rng.random() * W, rng.random() * H
    c = [WHITE, WHITE, CYAN, GOLD, PINK, PURPLE][rng.integers(0, 6)]
    a = 0.12 + 0.5 * rng.random() ** 2
    xi, yi = int(x), int(y)
    if 0 <= xi < W and 0 <= yi < H:
        dust[yi, xi] += col(c) * a
dust_img = Image.fromarray(np.clip(dust * 255, 0, 255).astype(np.uint8))
dg = np.asarray(dust_img.filter(ImageFilter.GaussianBlur(0.7 * S)), dtype=np.float64) / 255.0
img += dg * 2.2 + dust * 0.9

# --- étoile contour (clin d'œil au fond du thème) : cyan + décalage rose
def star_pts(cx, cy, R, rot=-90):
    pts = []
    for i in range(10):
        r = R if i % 2 == 0 else R * 0.382
        a = math.radians(rot + i * 36)
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts

SS = 2
layer = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 0))
d = ImageDraw.Draw(layer)
cx, cy, R = W * 0.62, H * 0.60, W * 0.54
off = 14 * S
def sp(cx_, cy_):
    p = [(x * SS, y * SS) for x, y in star_pts(cx_, cy_, R)]
    return p + [p[0]]
d.line(sp(cx + off, cy + off), fill=PINK + (55,), width=int(6 * S * SS), joint="curve")
d.line(sp(cx, cy), fill=CYAN + (75,), width=int(6 * S * SS), joint="curve")
layer = layer.resize((W, H), Image.LANCZOS)
glow = layer.filter(ImageFilter.GaussianBlur(14 * S))
for L, k in ((glow, 1.0), (layer, 1.0)):
    a = np.asarray(L, dtype=np.float64) / 255.0
    img = img * (1 - a[:, :, 3:4] * 0.0) + a[:, :, :3] * a[:, :, 3:4] * k

# --- grandes étoiles scintillantes à quatre branches
def flare(cx, cy, size, color, strength=1.0):
    global img
    r = int(size * 4)
    x0, x1, y0, y1 = max(0, int(cx - r)), min(W, int(cx + r)), max(0, int(cy - r)), min(H, int(cy + r))
    if x1 <= x0 or y1 <= y0: return
    rows, cols_ = np.mgrid[y0:y1, x0:x1]
    dx, dy = cols_ - cx, rows - cy
    dist = np.sqrt(dx ** 2 + dy ** 2)
    glow = np.exp(-(dist / (size * 0.55)) ** 2)
    ray_h = np.exp(-np.abs(dx) / (size * 1.5)) * np.exp(-(dy / (size * 0.05 + 0.6)) ** 2)
    ray_v = np.exp(-np.abs(dy) / (size * 1.5)) * np.exp(-(dx / (size * 0.05 + 0.6)) ** 2)
    core = np.exp(-(dist / (size * 0.16 + 1)) ** 2)
    val = strength * (0.55 * glow + 0.9 * (ray_h + ray_v) + 1.1 * core)
    c = col(color)
    white = np.array([1.0, 1.0, 1.0])
    mix = np.clip(core, 0, 1)[:, :, None]
    base = (c * (1 - mix) + white * mix)
    img[y0:y1, x0:x1, :] += base * val[:, :, None]

colors = [WHITE, CYAN, GOLD, WHITE, PINK, CYAN, WHITE, GOLD]
for i in range(26):
    x, y = rng.random() * W, rng.random() * H * 0.92
    size = (7 + 22 * rng.random() ** 2) * S
    flare(x, y, size, colors[i % len(colors)], 0.55 + 0.5 * rng.random())
for (fx, fy, sz, c) in ((0.80, 0.07, 30, GOLD), (0.20, 0.17, 24, CYAN), (0.55, 0.30, 20, WHITE)):
    flare(W * fx, H * fy, sz * S, c, 1.1)

# --- vignette douce + lignes de balayage très discrètes
vig = 1 - 0.28 * np.clip(((u - 0.5) ** 2 * 1.6 + (v - 0.5) ** 2 * 0.9) * 1.8, 0, 1)
img *= vig[:, :, None]
scan = np.ones(H); scan[:: max(2, int(round(3 * S)))] = 0.965
img *= scan[:, None, None]

# --- tramage pour éviter les bandes de dégradé, puis PNG
img = np.clip(img, 0, 1) * 255.0
noise = (rng.random((H, W, 3)) + rng.random((H, W, 3)) - 1.0)
res = np.clip(np.floor(img + 0.5 + noise * 0.9), 0, 255).astype(np.uint8)
Image.fromarray(res, "RGB").save(out, optimize=True)
print(out, W, H)
