#!/usr/bin/env bash
# Publishes the current commit as a GitHub release. Phones offer it as an update.
# Usage: tools/release.sh "First change | Premier changement" "Second change | Deuxième changement"
set -euo pipefail
cd "$(dirname "$0")/.."
stop() { echo "$1 Nothing was published." >&2; exit 1; }

[ $# -gt 0 ] || stop "Say what changed, one line for each change."
[ -z "$(git status --porcelain)" ] || stop "Commit your changes first."
[ "$(git branch --show-current)" = main ] || stop "Switch to the main branch first."
name=$(sed -n 's/.*versionName "\(.*\)".*/\1/p' app/build.gradle)
code=$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' app/build.gradle)

# Phones only see versions that go up, in the name and in the code.
last=$(gh release list --limit 50 --json tagName -q '.[].tagName' | sed -n 's/^v\([0-9.]*\)$/\1/p' | sort -V | tail -1)
if [ -n "$last" ]; then
  [ "$name" != "$last" ] && [ "$(printf '%s\n' "$last" "$name" | sort -V | tail -1)" = "$name" ] || stop "Version $name is not above the published $last: raise it in app/build.gradle."
  git fetch -q --tags
  old=$(git show "v$last:app/build.gradle" | sed -n 's/.*versionCode \([0-9]*\).*/\1/p')
  [ "$code" -gt "$old" ] || stop "versionCode $code must be above $old: raise it in app/build.gradle."
fi

# Only the empty app is ever published. A clean folder makes sure no older file is picked up.
rm -rf app/build/outputs/apk/plain
./gradlew -q :app:assemblePlainRelease
out=build/release; rm -rf "$out"; mkdir -p "$out"
for kind in universal arm64-v8a armeabi-v7a; do
  to="$out/health-papers-$kind.apk"; [ $kind = universal ] && to="$out/health-papers.apk"
  cp "app/build/outputs/apk/plain/release/app-plain-$kind-release.apk" "$to"
  inside=$(unzip -Z1 "$to")
  if grep -qiE '^assets/(records|boxes)|\.(db|zip|jpe?g)$' <<<"$inside"; then stop "$to carries records or photos."; fi
done

notes=""; for change in "$@"; do notes+="- $change"$'\n'; done
git push -q origin main
gh release create "v$name" "$out"/*.apk --title "Health papers $name" --notes "$notes" --target "$(git rev-parse HEAD)"
echo "Published $name"
