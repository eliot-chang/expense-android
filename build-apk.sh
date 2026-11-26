#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
android_sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
build_tools="${ANDROID_BUILD_TOOLS:-$android_sdk/build-tools/36.1.0}"
android_jar="${ANDROID_PLATFORM_JAR:-$android_sdk/platforms/android-35/android.jar}"
studio_java="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [[ -z "${JAVA_HOME:-}" && -x "$studio_java/bin/javac" ]]; then
    export JAVA_HOME="$studio_java"
fi
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}"

if [[ ! -f "$android_jar" || ! -x "$build_tools/aapt2" ]]; then
    echo "需要 Android SDK Platform 35 與 Build Tools 36.1.0。" >&2
    exit 1
fi

mkdir -p "$project/build"
staging="$(mktemp -d "$project/build/staging.XXXXXX")"
trap 'rm -rf "$staging"' EXIT
mkdir -p "$staging/classes" "$staging/dex" "$staging/generated" "$staging/assets"
cp -R "$project/app/src/main/assets/." "$staging/assets/"
cp "$project/licenses/material-design-icons.txt" "$staging/assets/"

"$build_tools/aapt2" compile --dir "$project/app/src/main/res" -o "$staging/resources.zip"
"$build_tools/aapt2" link -I "$android_jar" \
    --manifest "$project/app/src/main/AndroidManifest.xml" \
    -A "$staging/assets" \
    --java "$staging/generated" --version-code 17 --version-name 0.7.3 \
    -o "$staging/unsigned.apk" "$staging/resources.zip"

"${java_bin}javac" --release 8 -classpath "$android_jar" \
    -encoding UTF-8 -d "$staging/classes" "$staging/generated/com/eliot/accountbook/R.java" \
    "$project"/app/src/main/java/com/eliot/accountbook/*.java
"${java_bin}jar" cf "$staging/classes.jar" -C "$staging/classes" .
"$build_tools/d8" --min-api 26 --lib "$android_jar" \
    --output "$staging/dex" "$staging/classes.jar"
apk="$staging/unsigned.apk"
(cd "$staging/dex" && zip -q "$apk" classes.dex)
"$build_tools/zipalign" -p -f 4 "$apk" "$staging/aligned.apk"

# Signing:
# - Default uses an auto-generated local debug keystore under build/ (dev & personal sideload only).
# - For production / public releases, supply your own keystore via environment variables:
#   RELEASE_KEYSTORE, RELEASE_STORE_PASS, and optionally RELEASE_KEY_ALIAS, RELEASE_KEY_PASS.
if [[ -n "${RELEASE_KEYSTORE:-}" ]]; then
    if [[ ! -f "$RELEASE_KEYSTORE" || -z "${RELEASE_STORE_PASS:-}" ]]; then
        echo "使用 RELEASE_KEYSTORE 簽章時，需提供存在的金鑰庫檔案與 RELEASE_STORE_PASS 環境變數。" >&2
        exit 1
    fi
    sign_args=(--ks "$RELEASE_KEYSTORE" --ks-pass env:RELEASE_STORE_PASS)
    if [[ -n "${RELEASE_KEY_ALIAS:-}" ]]; then
        sign_args+=(--ks-key-alias "$RELEASE_KEY_ALIAS")
    fi
    if [[ -n "${RELEASE_KEY_PASS:-}" ]]; then
        sign_args+=(--key-pass env:RELEASE_KEY_PASS)
    fi
    "$build_tools/apksigner" sign "${sign_args[@]}" \
        --out "$staging/account-book.apk" "$staging/aligned.apk"
else
    keystore="$project/build/local-debug.keystore"
    if [[ ! -f "$keystore" ]]; then
        "${java_bin}keytool" -genkeypair -keystore "$keystore" -storepass android \
            -keypass android -alias accountbook-debug -keyalg RSA -keysize 2048 \
            -validity 10000 -dname "CN=AccountBook Debug"
    fi
    "$build_tools/apksigner" sign --ks "$keystore" --ks-pass pass:android \
        --out "$staging/account-book.apk" "$staging/aligned.apk"
fi
"$build_tools/apksigner" verify "$staging/account-book.apk"
mv "$staging/account-book.apk" "$project/build/account-book.apk"
printf '%s\n' "$project/build/account-book.apk"
