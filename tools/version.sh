#!/usr/bin/env bash
# Prints the version of the app.
set -euo pipefail
sed -n 's/^congressnavi = "\(.*\)"$/\1/p' "$(dirname "$0")/../gradle/libs.versions.toml" | grep .
