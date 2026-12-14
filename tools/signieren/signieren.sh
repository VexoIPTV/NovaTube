#!/bin/bash
# Signiert eine APK mit dem festen VexoTube-Schlüssel.
# Aufruf:  signieren.sh EINGABE.apk AUSGABE.apk ERWARTETES_ZERTIFIKAT_SHA256
# Umgebung: NOVA_KEYSTORE_B64 (Schlüsseldatei als Base64), NOVA_KEYSTORE_PASSWORD
set -euo pipefail
IN=$1; OUT=$2; EXPECTED=$3
DIR=$(cd "$(dirname "$0")" && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
umask 077

printf '%s' "$NOVA_KEYSTORE_B64" | base64 -d > "$WORK/key.jks"
printf '%s' "$NOVA_KEYSTORE_PASSWORD" > "$WORK/pw.txt"

JAR="$WORK/apksig.jar"
curl -fsSL --retry 3 -o "$JAR" https://dl.google.com/android/maven2/com/android/tools/build/apksig/8.11.1/apksig-8.11.1.jar
mkdir -p "$WORK/cls"
javac -cp "$JAR" -d "$WORK/cls" "$DIR/Resign.java"

mkdir -p "$(dirname "$OUT")"
java -cp "$JAR:$WORK/cls" Resign "$WORK/key.jks" "$WORK/pw.txt" "$IN" "$OUT"
RESULT=$(java -cp "$JAR:$WORK/cls" Resign verify "$OUT")
echo "$RESULT"
echo "$RESULT" | grep -q "verified=true" || { echo "Signatur ungültig"; exit 1; }
echo "$RESULT" | grep -q "cert-sha256=$EXPECTED" || { echo "Falscher Schlüssel: Zertifikat passt nicht zur installierten App"; exit 1; }
