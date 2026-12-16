#!/usr/bin/env bash
# Checks the Google Play AAB before it is uploaded (run by stars-play.yml, or by hand):
#   .github/scripts/check-play-aab.sh <bundletool.jar> <app.aab> [--signed]
# It can't promise Play accepts the app (Google also reviews it by hand), but it catches what
# Play's upload rejects: a broken bundle, libraries that don't fit 16 KB pages, a missing
# signature, and permissions the Play build must not have.
set -euo pipefail

BUNDLETOOL="$1"
AAB="$2"
SIGNED="${3:-}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
failed=0
fail() { echo "::error::$1"; failed=1; }

echo "== Bundle structure (bundletool validate)"
java -jar "$BUNDLETOOL" validate --bundle="$AAB" > "$WORK/validate.txt" || fail "bundletool validate failed"

echo "== 16 KB zip alignment of native libraries"
if java -jar "$BUNDLETOOL" dump config --bundle="$AAB" | grep -q '"PAGE_ALIGNMENT_16K"'; then
    echo "PAGE_ALIGNMENT_16K"
else
    fail "The bundle does not ask for 16 KB alignment (PAGE_ALIGNMENT_16K)"
fi

echo "== 16 KB ELF alignment of the 64-bit libraries"
unzip -q "$AAB" 'base/lib/*' -d "$WORK/libs"
count=0
for so in "$WORK"/libs/base/lib/arm64-v8a/*.so "$WORK"/libs/base/lib/x86_64/*.so; do
    [ -f "$so" ] || continue
    count=$((count + 1))
    # Every LOAD segment must be aligned to at least 16 KB (0x4000).
    while read -r align; do
        if (( align < 0x4000 )); then
            fail "$(basename "$(dirname "$so")")/$(basename "$so") is aligned to $align, needs 0x4000"
            break
        fi
    done < <(readelf -lW "$so" | awk '$1 == "LOAD" {print $NF}')
done
echo "$count libraries checked"

echo "== Permissions"
java -jar "$BUNDLETOOL" dump manifest --bundle="$AAB" \
    --xpath /manifest/uses-permission/@android:name > "$WORK/permissions.txt"
cat "$WORK/permissions.txt"
for banned in REQUEST_INSTALL_PACKAGES READ_PHONE_STATE MANAGE_EXTERNAL_STORAGE QUERY_ALL_PACKAGES; do
    if grep -q "android.permission.$banned\$" "$WORK/permissions.txt"; then
        fail "The Play build must not ask for $banned"
    fi
done

echo "== No piracy wording (Play removes apps that encourage piracy)"
if java -jar "$BUNDLETOOL" dump resources --bundle="$AAB" --values | grep -qi "pirata"; then
    fail "A string says \"pirata\": replace it in app_mojo/src/play/res"
else
    echo "none"
fi

echo "== APKs Play would make from it (bundletool build-apks)"
java -jar "$BUNDLETOOL" build-apks --bundle="$AAB" --output="$WORK/app.apks" --overwrite > /dev/null \
    || fail "bundletool build-apks failed"

if [ "$SIGNED" = "--signed" ]; then
    echo "== Upload signature"
    if jarsigner -verify "$AAB" | grep -q "jar verified"; then
        jarsigner -verify -verbose -certs "$AAB" | grep -m1 -E "CN=" || true
    else
        fail "The AAB is not signed"
    fi
fi

if [ "$failed" != 0 ]; then
    echo "The Play AAB has problems (see the errors above)."
    exit 1
fi
echo "All checks passed."
