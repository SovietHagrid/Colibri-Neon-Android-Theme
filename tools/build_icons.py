#!/usr/bin/env python3
"""Rasterise le pack d'icônes Hagridienne Néon vers app/src/main/assets/icons
et génère l'index alias -> icône (assets/icon_index.txt)."""
import os, sys, subprocess, shutil
from concurrent.futures import ThreadPoolExecutor

SRC = sys.argv[1]            # .../share/icons/hagridienne-neon/scalable/apps
OUT = sys.argv[2]            # .../assets
SIZE = 192

os.makedirs(os.path.join(OUT, "icons"), exist_ok=True)
index = {}
targets = {}
for name in sorted(os.listdir(SRC)):
    if not name.endswith(".svg"):
        continue
    p = os.path.join(SRC, name)
    real = os.path.realpath(p)
    if not real.startswith(os.path.realpath(SRC)) or not os.path.isfile(real):
        continue
    # Certains "liens" sont de petits fichiers texte contenant le nom de la cible.
    with open(real, "rb") as fh:
        head = fh.read(256)
    hops = 0
    while not head.lstrip().startswith(b"<") and hops < 5:
        ref = head.decode("utf-8", "ignore").strip()
        real = os.path.realpath(os.path.join(os.path.dirname(real), ref))
        if not os.path.isfile(real):
            real = None
            break
        with open(real, "rb") as fh:
            head = fh.read(256)
        hops += 1
    if real is None:
        continue
    t = os.path.basename(real)[:-4]
    # aapt refuse les noms qui ne diffèrent que par la casse : tout en minuscules
    tl = t.lower()
    if tl not in targets:
        targets[tl] = t
    index[name[:-4]] = tl

def render(tl):
    t = targets[tl]
    svg = os.path.join(SRC, t + ".svg")
    png = os.path.join("/tmp/rh_png", tl + ".png")
    out = os.path.join(OUT, "icons", tl + ".webp")
    subprocess.run(["rsvg-convert", "-w", str(SIZE), "-h", str(SIZE), svg, "-o", png], check=True)
    subprocess.run(["convert", png, "-define", "webp:lossless=true", "-define", "webp:method=6", out], check=True)

os.makedirs("/tmp/rh_png", exist_ok=True)
with ThreadPoolExecutor(8) as ex:
    list(ex.map(render, sorted(targets)))

with open(os.path.join(OUT, "icon_index.txt"), "w", encoding="utf-8") as f:
    for a in sorted(index):
        f.write(f"{a}\t{index[a]}\n")
print(len(targets), "icônes,", len(index), "alias")
