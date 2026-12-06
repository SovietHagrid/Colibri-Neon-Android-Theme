#!/usr/bin/env python3
"""Valide maps_src.txt / keywords_src.txt contre l'index d'icônes et génère les assets."""
import sys, os
assets = sys.argv[1]
tools = os.path.dirname(os.path.abspath(__file__))
index = {}
for line in open(os.path.join(assets, "icon_index.txt"), encoding="utf-8"):
    a, t = line.rstrip("\n").split("\t")
    index.setdefault(a.lower(), t)

def pick(keys):
    for k in keys.split("|"):
        if k.strip().lower() in index:
            return k.strip().lower()
    return None

missing = []
pkg_lines = []
for raw in open(os.path.join(tools, "maps_src.txt"), encoding="utf-8"):
    raw = raw.strip()
    if not raw or raw.startswith("#"):
        continue
    keys, pkgs = raw.split("::")
    k = pick(keys.strip())
    if not k:
        missing.append(keys.strip()); continue
    for p in pkgs.split():
        pkg_lines.append((p, k))
seen = {}
for p, k in pkg_lines:
    seen.setdefault(p, k)          # la première définition gagne
with open(os.path.join(assets, "package_map.txt"), "w", encoding="utf-8") as f:
    for p in sorted(seen):
        f.write(f"{p}\t{seen[p]}\n")

kw_lines = []
for raw in open(os.path.join(tools, "keywords_src.txt"), encoding="utf-8"):
    raw = raw.strip()
    if not raw or raw.startswith("#"):
        continue
    kws, keys = raw.split("::")
    k = pick(keys.strip())
    if not k:
        missing.append("KW " + keys.strip()); continue
    for w in kws.split("|"):
        kw_lines.append((w.strip(), k))
with open(os.path.join(assets, "keyword_map.txt"), "w", encoding="utf-8") as f:
    for w, k in kw_lines:
        f.write(f"{w}\t{k}\n")
print(len(seen), "paquets,", len(kw_lines), "mots-clés ; clés introuvables :", missing)
