#!/usr/bin/env bash
# Prints the section of a version in CHANGELOG.md. Fails if the tag is not the version of the app or has no section.
set -euo pipefail
cd "$(dirname "$0")/.."

version="${1#v}"
app=$(sed -n 's/^congressnavi = "\(.*\)"$/\1/p' gradle/libs.versions.toml)
[[ "$version" == "$app" ]] || { echo "The tag says $version, but the app is $app." >&2; exit 1; }

notes=$(awk -v start="## $version (" '/^## /{on = index($0, start) == 1; next} on' CHANGELOG.md | sed '/./,$!d')
[[ -n "$notes" ]] || { echo "CHANGELOG.md has nothing about $version." >&2; exit 1; }
echo "$notes"
