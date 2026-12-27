#!/usr/bin/env bash
# Prints latest.json, which tells the app on the phones about this APK. The notes come from CHANGELOG.md.
set -euo pipefail

apk=$1
here=$(dirname "$0")
version=$("$here/version.sh")
tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)

badging=$("$tools/aapt2" dump badging "$apk")
code=$(sed -n "1s/^package:.* versionCode='\([0-9]*\)'.*/\1/p" <<< "$badging")
min_sdk=$(sed -n "s/^\(minSdkVersion\|sdkVersion\):'\([0-9]*\)'.*/\2/p" <<< "$badging" | head -1)
[[ -n "$code" && -n "$min_sdk" ]] || { echo "$apk has no version code or minSdk." >&2; exit 1; }
grep -q "^uses-permission: name='android.permission.REQUEST_INSTALL_PACKAGES'" <<< "$badging" || { echo "$apk cannot update itself." >&2; exit 1; }

# The app shows at most 2000 characters.
"$here/release-notes.sh" | jq -Rs \
    --argjson versionCode "$code" --arg versionName "$version" --argjson minSdk "$min_sdk" \
    --argjson size "$(stat -c %s "$apk")" --arg sha256 "$(sha256sum "$apk" | cut -d' ' -f1)" \
    '{$versionCode, $versionName, $minSdk, $size, $sha256, notes: (sub("\\s+$"; "") | .[:2000])}'
