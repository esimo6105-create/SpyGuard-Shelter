#!/data/data/com.termux/files/usr/bin/bash
# Termux port of Shelter's repackage.sh
#
# Google Play does not yet allow MANAGE_EXTERNAL_STORAGE apps
# so we have to work around this for now.
#
# Differences from the desktop version:
#   * uses Termux's native zipalign/apksigner instead of $ANDROID_HOME/build-tools/*
#   * decodes with --no-src and rebuilds with --use-aapt2 -a <termux aapt2>,
#     because apktool's bundled aapt2 is x86_64 and dies on the phone's ARM CPU
#   * builds in $HOME (the /sdcard mount is emulated and breaks apktool)
#
# Usage: bash repackage-termux.sh /sdcard/Download/Shelter.apk

set -uo pipefail

say() { printf '\n==> %s\n' "$*"; }
warn() { printf 'WARN: %s\n' "$*" >&2; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

# ---------------------------------------------------------------- preflight ---
APK="${1:-}"
[ -n "$APK" ] || die "usage: bash $(basename "$0") /sdcard/Download/Shelter.apk"
[ -f "$APK" ] || die "APK not found: $APK"

case "${PREFIX:-}" in
    */com.termux/*) ;;
    *) die "This script is meant to run inside Termux (PREFIX=${PREFIX:-unset})" ;;
esac

say "Checking toolchain"
missing=()
for t in apktool aapt2 zipalign apksigner java; do
    command -v "$t" >/dev/null 2>&1 || missing+=("$t")
done
if [ ${#missing[@]} -gt 0 ]; then
    die "missing: ${missing[*]}
Install them with:
  pkg update && pkg install -y apktool aapt2 zipalign apksigner openjdk-21"
fi
apktool --version >/dev/null 2>&1 \
    || die "apktool is installed but won't run - check 'pkg install openjdk-21'"

# ------------------------------------------------------------------ workspace ---
BUILD="$HOME/shelter-repackage"
rm -rf "$BUILD"
mkdir -p "$BUILD" || die "cannot create $BUILD"
cp "$APK" "$BUILD/shelter-original.apk" || die "cannot copy APK into $BUILD"
cd "$BUILD" || die "cannot cd $BUILD"

# --------------------------------------------------------------------- decode ---
say "Repackaging Shelter ($APK) for Google Play"
apktool d -f --no-src -o work shelter-original.apk || die "apktool decode failed"

# --------------------------------------------------------------------- patch ---
MAN="work/AndroidManifest.xml"
[ -f "$MAN" ] || die "decode produced no AndroidManifest.xml"

say "Removing MANAGE_EXTERNAL_STORAGE from manifest"
sed -i -E 's@[[:space:]]*<uses-permission[^>]*android:name="android.permission.MANAGE_EXTERNAL_STORAGE"[^>]*/>@@g' "$MAN"
if grep -q 'MANAGE_EXTERNAL_STORAGE' "$MAN"; then
    warn "MANAGE_EXTERNAL_STORAGE still present - inspect $MAN by hand"
else
    echo "    removed"
fi

say "Disabling File Shuttle in preferences"
PREFS="work/res/xml/preferences_settings.xml"
if [ -f "$PREFS" ]; then
    sed -i 's@android:key="settings_cross_profile_file_chooser"@android:key="settings_cross_profile_file_chooser" android:enabled="false"@' "$PREFS"
    if grep -q 'settings_cross_profile_file_chooser" android:enabled="false"' "$PREFS"; then
        echo "    disabled"
    else
        warn "pattern not found in $PREFS - check the resource by hand"
    fi
else
    warn "$PREFS not found - skipping File Shuttle patch"
fi

say "Tagging version name as -google"
sed -i -e "s/versionName: '\(.*\)'/versionName: '\\1-google'/" work/apktool.yml
grep -q "versionName: '.*-google'" work/apktool.yml \
    || warn "versionName not tagged - check work/apktool.yml"
grep -m1 "versionName:" work/apktool.yml | sed 's/^/    /'

# ---------------------------------------------------------------------- build ---
say "Building new APK"
AAPT2="$(command -v aapt2)"
apktool b -f --use-aapt2 -a "$AAPT2" work -o app-release-google.apk \
    || die "apktool build failed"

# -------------------------------------------------------------------- signing ---
say "Zipaligning the new APK"
zipalign -p -f 4 app-release-google.apk app-release-google-aligned.apk \
    || die "zipalign failed"

say "Signing the new APK"
read -r -p "Enter keystore path: " KS_PATH
KS_PATH="${KS_PATH/#\~/$HOME}"
if [ ! -f "$KS_PATH" ]; then
    die "keystore not found: $KS_PATH
Create one first:
  keytool -genkeypair -v -keystore $HOME/shelter.keystore -alias shelter \\
    -keyalg RSA -keysize 2048 -validity 10000"
fi
read -r -p "Enter key alias: " KS_ALIAS

apksigner sign --ks "$KS_PATH" --ks-key-alias "$KS_ALIAS" \
    --out app-release-google-signed.apk app-release-google-aligned.apk \
    || die "apksigner failed"

say "Verifying signature"
apksigner verify --print-certs app-release-google-signed.apk \
    || die "signature verification failed"

# ---------------------------------------------------------------------- done ---
rm -rf work

OUT="$BUILD/app-release-google-signed.apk"
if [ -d /sdcard/Download ] && cp "$OUT" /sdcard/Download/ 2>/dev/null; then
    OUT="/sdcard/Download/app-release-google-signed.apk"
fi

say "Done"
echo "    signed APK: $OUT"
echo "    install with:  termux-open \"$OUT\"   (or tap it in a file manager)"
