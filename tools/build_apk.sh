#!/usr/bin/env bash
# Compile le launcher sans Gradle : javac + dx + aapt + zipalign + apksigner.
# Prérequis (Debian/Ubuntu) : aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 librsvg2-bin imagemagick
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MAIN="$ROOT/app/src/main"
OUT="$ROOT/build"
ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
ICON_SVG="${ICON_SVG:-}"          # facultatif : SVG de l'icône du launcher
KEYSTORE="${KEYSTORE:-$ROOT/rh-debug.keystore}"

rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/gen"

# icônes de lancement (étoile du pack)
if [ -n "$ICON_SVG" ] && [ -f "$ICON_SVG" ]; then
  for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
    d="${spec%%:*}"; s="${spec##*:}"
    mkdir -p "$MAIN/res/mipmap-$d"
    rsvg-convert -w "$s" -h "$s" "$ICON_SVG" -o "$MAIN/res/mipmap-$d/ic_launcher.png"
  done
fi

# 1. ressources + assets
aapt package -f -M "$MAIN/AndroidManifest.xml" -S "$MAIN/res" -A "$MAIN/assets" \
  -I "$ANDROID_JAR" -J "$OUT/gen" -F "$OUT/app-unsigned.apk" \
  --min-sdk-version 23 --target-sdk-version 34 --version-code 4 --version-name 0.4.0

# 2. Java -> bytecode (Java 8, sans lambdas : dx ne les désucre pas)
find "$MAIN/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

# 3. bytecode -> dex
dalvik-exchange --dex --min-sdk-version=23 --output="$OUT/classes.dex" "$OUT/classes"
( cd "$OUT" && aapt add app-unsigned.apk classes.dex >/dev/null )

# 4. alignement + signature
zipalign -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias rh -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Republique Hagridienne, O=Soviet Hagrid, C=CA" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/Colibri-Neon-Launcher.apk" "$OUT/app-aligned.apk"
apksigner verify --verbose "$OUT/Colibri-Neon-Launcher.apk" | head -5
ls -la "$OUT/Colibri-Neon-Launcher.apk"
