#!/usr/bin/env python3
"""Génère des icônes néon « maison » (téléphone, SMS, contacts, caméra…) au style du pack,
les rasterise dans assets/icons/rh-*.webp et redirige les alias génériques vers elles.
Usage : make_glyphs.py <assets>   (à lancer après build_icons.py, avant build_maps.py)"""
import os, sys, subprocess, tempfile

OUT = sys.argv[1]
SIZE = 192
C = dict(cyan="#00f5ff", pink="#ff00cc", gold="#ffd700", lime="#00ff88", red="#ff5577",
         blue="#3b82f6", orange="#ff8a1f", purple="#a855f7")

# nom : (couleur, svg du glyphe en coordonnées 128, alias redirigés)
G = {
 "phone": ("lime",
   '<path d="M34 38 L47 32 L56 50 L47 57 C51 67 57 73 67 77 L74 68 L92 77 L85 90 C58 94 30 66 34 38 Z"/>',
   ["dialer", "phone", "telephone", "phone-app", "dialer-app", "call-start", "calls", "plasma-dialer", "org.kde.plasma.dialer", "org.gnome.Calls"]),
 "sms": ("cyan",
   '<path d="M28 34 H92 V78 H54 L38 92 V78 H28 Z"/><path d="M44 56 h2 M58 56 h2 M72 56 h2" stroke-width="8"/>',
   ["messages", "messages-app", "sms", "message", "mms", "google-messages", "android-messages", "messaging", "sms-app", "spacebar", "org.kde.spacebar", "chatty"]),
 "contacts": ("gold",
   '<rect x="42" y="30" width="24" height="26"/><path d="M30 92 V82 H78 V92 Z M84 40 H92 M84 52 H92 M84 64 H92"/>',
   ["contacts", "contacts-app", "address-book", "phonebook", "org.kde.phonebook", "plasma-phonebook"]),
 "camera": ("pink",
   '<path d="M28 46 H44 L50 36 H72 L78 46 H94 V88 H28 Z"/><circle cx="61" cy="66" r="13"/>',
   ["camera-app", "camera-photo-app", "camera"]),
 "gallery": ("purple",
   '<rect x="28" y="34" width="68" height="52"/><path d="M28 80 L50 56 L64 70 L76 58 L96 78"/><circle cx="78" cy="48" r="5"/>',
   ["photos", "photos-app", "gallery", "gallery-app"]),
 "calendar": ("red",
   '<rect x="30" y="38" width="64" height="52"/><path d="M30 54 H94 M46 30 V44 M78 30 V44 M44 66 h2 M60 66 h2 M76 66 h2 M44 78 h2 M60 78 h2"/>',
   ["calendar", "calendar-app", "calendar-today", "google-calendar", "gnome-calendar", "office-calendar", "view-pim-calendar", "accessories-calendar"]),
 "clock": ("orange",
   '<circle cx="61" cy="62" r="30"/><path d="M61 42 V62 L75 70"/>',
   ["clock", "clock-app", "alarm", "alarm-clock"]),
 "calculator": ("blue",
   '<rect x="36" y="28" width="50" height="64"/><path d="M44 36 H78 V48 H44 Z M46 62 h2 M60 62 h2 M74 62 h2 M46 74 h2 M60 74 h2 M74 74 h2" />',
   ["calculator", "calculator-app"]),
 "settings": ("cyan",
   '<circle cx="61" cy="62" r="23"/><circle cx="61" cy="62" r="31" stroke-width="9" stroke-linecap="butt" stroke-dasharray="9 7.2"/><circle cx="61" cy="62" r="8"/>',
   ["settings", "settings-app", "settings-configure"]),
 "files": ("gold",
   '<path d="M28 42 V90 H94 V50 H66 L58 38 H28 Z"/>',
   ["files", "file-manager", "files-app"]),
 "music": ("pink",
   '<path d="M50 80 V38 L84 30 V72"/><ellipse cx="44" cy="82" rx="9" ry="7"/><ellipse cx="78" cy="74" rx="9" ry="7"/>',
   ["audio-player", "music-player", "music", "music-app"]),
 "maps": ("lime",
   '<path d="M61 94 L38 64 A26 26 0 1 1 84 64 Z"/><circle cx="61" cy="52" r="9"/>',
   ["maps", "maps-app", "navigation"]),
 "notes": ("gold",
   '<path d="M36 28 H84 V92 H36 Z M46 44 H74 M46 58 H74 M46 72 H62"/>',
   ["notes", "notes-app", "memo"]),
 "recorder": ("red",
   '<rect x="51" y="28" width="20" height="38" rx="10"/><path d="M40 58 A21 21 0 0 0 82 58 M61 79 V92 M49 92 H73"/>',
   ["sound-recorder", "voice-recorder", "recorder"]),
 "store": ("lime",
   '<path d="M34 50 H88 V92 H34 Z M47 50 V44 A14 14 0 0 1 75 44 V50"/>',
   ["store", "discover", "app-store", "play-store"]),

}

def svg(color, body):
    c = C[color]
    def dark(h):
        r, g, b = int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16)
        return "#%02x%02x%02x" % (int(r * .45), int(g * .45), int(b * .45))
    sty = 'fill="none" stroke-width="6" stroke-linejoin="miter" stroke-linecap="square"'
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 128 128">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#0a1632"/><stop offset="1" stop-color="#140528"/></linearGradient></defs>
<rect x="12" y="12" width="108" height="108" rx="5" fill="{dark(c)}"/>
<rect x="6" y="6" width="108" height="108" rx="5" fill="url(#g)" stroke="{c}" stroke-width="4"/>
<rect x="97" y="15" width="3" height="3" fill="#fff" opacity=".75"/>
<rect x="96" y="95" width="2" height="2" fill="{C['cyan']}" opacity=".75"/>
<rect x="14" y="58" width="2" height="2" fill="{C['gold']}" opacity=".75"/>
<g transform="translate(3 3)" stroke="{dark(c)}" {sty}>{body}</g>
<g stroke="{c}" {sty}>{body}</g>
</svg>'''

idx_path = os.path.join(OUT, "icon_index.txt")
index = {}
with open(idx_path, encoding="utf-8") as f:
    for line in f:
        a, _, t = line.rstrip("\n").partition("\t")
        if a:
            index[a] = t
tmp = tempfile.mkdtemp()
for name, (color, body, aliases) in G.items():
    s = os.path.join(tmp, name + ".svg")
    open(s, "w").write(svg(color, body))
    png = os.path.join(tmp, name + ".png")
    out = os.path.join(OUT, "icons", f"rh-{name}.webp")
    subprocess.run(["rsvg-convert", "-w", str(SIZE), "-h", str(SIZE), s, "-o", png], check=True)
    subprocess.run(["convert", png, "-define", "webp:lossless=true", "-define", "webp:method=6", out], check=True)
    index[f"rh-{name}"] = f"rh-{name}"
    for a in aliases:
        index[a] = f"rh-{name}"
with open(idx_path, "w", encoding="utf-8") as f:
    for a in sorted(index):
        f.write(f"{a}\t{index[a]}\n")
print(len(G), "icônes maison")
