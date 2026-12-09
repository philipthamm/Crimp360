#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${CRIMP360_KEYSTORE:?Provide the private Crimp360 keystore path}"
: "${CRIMP360_SIGNING_PASSWORD_FILE:?Provide the password file path}"

build_tools="$ANDROID_HOME/build-tools/35.0.0"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
output="app/build/outputs/crimp360-release"
mkdir -p "$output"
"$build_tools/zipalign" -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk "$work/aligned.apk"
"$build_tools/apksigner" sign --ks "$CRIMP360_KEYSTORE" --ks-key-alias crimp360 \
    --ks-pass "file:$CRIMP360_SIGNING_PASSWORD_FILE" --out "$work/Crimp360.apk" "$work/aligned.apk"
"$build_tools/apksigner" verify "$work/Crimp360.apk"
"$build_tools/zipalign" -c -P 16 4 "$work/Crimp360.apk"
mv "$work/Crimp360.apk" "$output/Crimp360.apk"
(cd "$output" && sha256sum Crimp360.apk > SHA256SUMS)
