#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${VETDESK_SDK:-/tmp/vetdesk-sdk}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
manifest="$root/android/app/src/main/AndroidManifest.xml"
platform="$sdk/android-35/android.jar"
tools="$sdk/android-15"
if [[ ! -x "$tools/apksigner" ]]; then tools="$(dirname "$(find "$sdk" -maxdepth 3 -type f -name apksigner | head -1)")"; fi
[[ -f "$root/web/index.html" && -x "$tools/apksigner" ]] || { echo 'Missing bundled web UI or Android build tools' >&2; exit 1; }
sed 's#<manifest xmlns:android=#<manifest package="app.rajuvas.prep" android:versionCode="2" android:versionName="1.1" xmlns:android=#' "$manifest" > "$tmp/AndroidManifest.xml"
"$sdk/aapt2" compile --dir "$root/android/app/src/main/res" -o "$tmp/res.zip"
"$sdk/aapt2" link -I "$platform" --manifest "$tmp/AndroidManifest.xml" --min-sdk-version 23 --target-sdk-version 35 -A "$root/web" -o "$tmp/unsigned.apk" "$tmp/res.zip"
mkdir -p "$tmp/classes" "$tmp/dex" "$root/out"
java -jar "$sdk/ecj.jar" -proc:none -source 8 -target 8 -bootclasspath "$platform" -d "$tmp/classes" "$root/android/app/src/main/java/app/rajuvas/prep/MainActivity.java"
java -cp "$sdk/r8.jar" com.android.tools.r8.D8 --release --min-api 23 --lib "$platform" --output "$tmp/dex" $(find "$tmp/classes" -name '*.class')
(cd "$tmp/dex"; zip -q -0 "$tmp/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
keystore="${VETDESK_KEYSTORE:-$root/out/vetdesk-dev.jks}"
if [[ ! -f "$keystore" ]]; then
  keytool -genkeypair -keystore "$keystore" -storepass android -keypass android -alias vetdesk -dname 'CN=Fieldbook Development' -keyalg RSA -keysize 2048 -validity 10000 -noprompt >/dev/null
fi
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias vetdesk --ks-pass pass:android --key-pass pass:android --out "$root/out/Fieldbook-1.1.apk" "$tmp/aligned.apk"
"$tools/apksigner" verify --verbose "$root/out/Fieldbook-1.1.apk"
"$sdk/aapt2" dump badging "$root/out/Fieldbook-1.1.apk" | head -n 13
unzip -tq "$root/out/Fieldbook-1.1.apk"
sha256sum "$root/out/Fieldbook-1.1.apk"
