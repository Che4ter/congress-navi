#!/usr/bin/env bash
# Checks that an APK has the certificate from gradle.properties and the version of the app.
set -euo pipefail

apk=$1
version=$("$(dirname "$0")/version.sh")
properties="$(dirname "$0")/../gradle.properties"
tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)

expected=$(sed -n 's/^congressnavi\.releases\.certificate=//p' "$properties")
report=$("$tools/apksigner" verify --print-certs "$apk")
actual=$(sed -n 's/^.*certificate SHA-256 digest: //p' <<< "$report" | sort -u)
[[ -n "$expected" && "$actual" == "$expected" ]] || { echo "Signed with ${actual:-nothing}, expected $expected." >&2; exit 1; }

badging=$("$tools/aapt2" dump badging "$apk")
[[ "$badging" == "package: name='app.congressnavi' "*" versionName='$version' "* ]] || { echo "This is not app.congressnavi $version." >&2; exit 1; }
echo "app.congressnavi $version, signed with $actual"
