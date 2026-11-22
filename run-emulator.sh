#!/bin/bash
set -euo pipefail

project="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
android_sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
requested="${1:-}"
ports=(5075 5037)
if [[ -n "${ACCOUNTBOOK_ADB_PORT:-}" ]]; then
    ports=("$ACCOUNTBOOK_ADB_PORT")
fi

if [[ ( -n "$requested" && ! "$requested" =~ ^emulator-[0-9]+$ ) ||
      ! "${ports[0]}" =~ ^[0-9]+$ ]]; then
    echo "請指定本機 Android 模擬器及有效的 ADB 連接埠。" >&2
    exit 1
fi

adb_path="$android_sdk/platform-tools/adb"
selected=""
for port in "${ports[@]}"; do
    devices="$("$adb_path" -P "$port" devices 2>/dev/null || true)"
    for serial in $(awk '$1 ~ /^emulator-[0-9]+$/ && $2 == "device" { print $1 }' <<< "$devices"); do
        if [[ -n "$requested" ]]; then
            [[ "$serial" == "$requested" ]] || continue
        else
            name="$("$adb_path" -P "$port" -s "$serial" emu avd name 2>/dev/null | tr -d '\r' | sed -n '1p')"
            [[ "$name" == AccountBook_Mac ]] || continue
        fi
        selected="$serial"
        break 2
    done
done

if [[ -z "$selected" ]]; then
    echo "請先開啟 AccountBook_Mac 模擬器，並等候 Android 開機完成。" >&2
    exit 1
fi

adb=("$adb_path" -P "$port" -s "$selected")
bash "$project/build-apk.sh"
"${adb[@]}" install -r "$project/build/account-book.apk"
"${adb[@]}" shell am start -W -n com.eliot.accountbook/.MainActivity
