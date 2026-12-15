#!/usr/bin/env bash
# Run from the main branch with a clean tree and the private signing files.
set -euo pipefail
test "$(git branch --show-current)" = main
test -z "$(git status --porcelain)"
tools="${ANDROID_HOME:?}/build-tools/35.0.0"
gradle :app:assembleRelease
src=app/build/outputs/apk/release/app-release-unsigned.apk
version=$("$tools/aapt" dump badging "$src" | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p")
test -n "$version"
apk="FanPilot-$version.apk"
"$tools/apksigner" sign --ks "$HOME/.fanpilot/key.p12" --ks-pass file:"$HOME/.fanpilot/password" --out "$apk" "$src"
"$tools/apksigner" verify --print-certs "$apk" | grep -F "$(cat signing.sha256)"
test ! -e "downloads/$apk"
mkdir -p downloads build
cp "$apk" downloads/
printf '%s\n' "$version" >downloads/latest.txt
sed -E "s@/downloads/FanPilot-[0-9]+\.apk@/downloads/$apk@g" README.md >build/README-release.md
cp build/README-release.md README.md
git add -f "downloads/$apk" downloads/latest.txt README.md
git commit -m "Release FanPilot build $version"
git push origin HEAD:main
