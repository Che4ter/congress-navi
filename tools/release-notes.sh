#!/usr/bin/env bash
# Prints the section of the current version in CHANGELOG.md, or fails if there is none.
set -euo pipefail
cd "$(dirname "$0")/.."

version=$(tools/version.sh)
notes=$(awk -v start="## $version (" '/^## /{on = index($0, start) == 1; next} on' CHANGELOG.md | sed '/./,$!d')
[[ -n "$notes" ]] || { echo "CHANGELOG.md has nothing about $version." >&2; exit 1; }
echo "$notes"
