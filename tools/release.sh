#!/usr/bin/env bash
# Checks and raises the version, pushes main and release after a yes, and verifies the APK of the draft. See docs/building.md.
#
#     tools/release.sh 1.2.3
set -euo pipefail
cd "$(dirname "$0")/.."

fail() { echo "$*" >&2; exit 1; }

version=${1:-}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "Usage: tools/release.sh <major.minor.patch>"
[[ -n "${ANDROID_HOME:-}" ]] || fail "ANDROID_HOME is not set."
command -v gh > /dev/null || fail "gh is missing."
repository=$(sed -n 's/^congressnavi\.releases\.repository=//p' gradle.properties)
versions=gradle/libs.versions.toml

old=$(tools/version.sh)
[[ "$old" != "$version" && "$(printf '%s\n' "$old" "$version" | sort -V | tail -1)" == "$version" ]] || fail "$version is not newer than $old."
[[ -z "$(git status --porcelain)" ]] || fail "There are changes that are not committed."
branch=$(git branch --show-current)
[[ -n "$branch" ]] || fail "No branch is checked out."
git fetch -q origin main
git merge-base --is-ancestor origin/main HEAD || fail "origin/main has commits that are missing here."
[[ -z "$(git ls-remote --tags origin "v$version")" ]] || fail "v$version already exists."
[[ -n "$(awk '/^## /{on = $0 == "## Unreleased"; next} on' CHANGELOG.md | tr -d '[:space:]')" ]] || fail "CHANGELOG.md has nothing below «## Unreleased»."

# The checkout was clean, so until the commit everything can go back.
trap 'git checkout -q -- "$versions" CHANGELOG.md' EXIT
sed -i.bak "s/^congressnavi = \".*\"\$/congressnavi = \"$version\"/" "$versions"
sed -i.bak "s/^## Unreleased\$/## $version ($(TZ=Europe/Berlin date +%F))/" CHANGELOG.md
rm "$versions.bak" CHANGELOG.md.bak
notes=$(tools/release-notes.sh)
./gradlew check

printf '\nCongress Navi %s\n\n%s\n\nThese commits go to main:\n' "$version" "$notes"
git log --format='  %h %s' origin/main..HEAD
read -rp "Commit, push main and release of $repository? [y/N] " answer || answer=
[[ "$answer" == y ]] || fail "Nothing was pushed."

git commit -qm "chore: version $version" -- "$versions" CHANGELOG.md
trap - EXIT
if [[ "$branch" != main ]]; then
    git fetch -q . HEAD:main || fail "The local main has other commits. The new version is only committed on $branch."
fi
git push -q --atomic origin HEAD:refs/heads/main HEAD:refs/heads/release
commit=$(git rev-parse HEAD)
echo "Pushed ${commit:0:7}."

run=
for _ in {1..12}; do
    run=$(gh api "repos/$repository/actions/runs?head_sha=$commit&branch=release" --jq '.workflow_runs[0].id // empty')
    [[ -n "$run" ]] && break
    sleep 5
done
[[ -n "$run" ]] || fail "GitHub started no workflow."
echo "Waiting for https://github.com/$repository/actions/runs/$run"
state=
for _ in {1..90}; do
    state=$(gh api "repos/$repository/actions/runs/$run" --jq '"\(.status) \(.conclusion)"')
    [[ "$state" == completed* ]] && break
    sleep 20
done
[[ "$state" == "completed success" ]] || fail "The workflow ended with: $state"

folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT
gh api "repos/$repository/releases" --jq ".[] | select(.tag_name == \"v$version\") | .assets[] | \"\(.id) \(.name)\"" |
    while read -r id name; do
        gh api -H 'Accept: application/octet-stream' "repos/$repository/releases/assets/$id" > "$folder/$name"
    done
(cd "$folder" && sha256sum -c ./*.sha256)
tools/verify-apk.sh "$folder/congress-navi-$version.apk"
echo "The draft is ready: https://github.com/$repository/releases"
