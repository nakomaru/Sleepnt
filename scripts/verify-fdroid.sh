#!/usr/bin/env bash
# Checks the properties F-Droid (and privacy-minded users) care about, on built APKs.
#   usage: scripts/verify-fdroid.sh app-one.apk [app-two.apk ...]
# Needs the Android SDK build-tools (aapt2, apkanalyzer) via $ANDROID_HOME or on PATH.
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
find_tool() { # newest build-tools copy of $1, or whatever is on PATH
  if command -v "$1" >/dev/null 2>&1; then command -v "$1"; return 0; fi
  if [ -n "$SDK" ]; then
    local found
    found="$(ls -d "$SDK"/build-tools/*/"$1" 2>/dev/null | sort -V | tail -n 1 || true)"
    [ -n "$found" ] && echo "$found"
  fi
  return 0
}
AAPT2="$(find_tool aapt2)"
[ -n "$AAPT2" ] || { echo "aapt2 not found (set ANDROID_HOME)"; exit 2; }

fail=0
check() { # description, command-that-must-succeed
  if eval "$2"; then echo "  ok    $1"; else echo "  FAIL  $1"; fail=1; fi
}

for apk in "$@"; do
  echo "== $apk"
  perms="$("$AAPT2" dump permissions "$apk" 2>/dev/null)"
  check "no INTERNET permission"            '! grep -q "android.permission.INTERNET" <<<"$perms"'
  check "no ACCESS_NETWORK_STATE permission" '! grep -q "ACCESS_NETWORK_STATE" <<<"$perms"'
  check "no dependency-info blob (dependencies.pb)" '! unzip -l "$apk" | grep -q "dependencies.pb"'
  check "no Google Play services / Firebase / ML Kit classes" \
    '! unzip -p "$apk" "classes*.dex" 2>/dev/null | strings | grep -Eq "com/google/(android/gms|firebase|mlkit)"'
  # Native code is allowed only from the AndroidX libraries we use (Apache-2.0, see THIRD_PARTY.md).
  check "native libraries are only the documented AndroidX ones" \
    '! unzip -l "$apk" | grep "\.so$" | awk "{print \$4}" | sed "s#.*/##" | sort -u | grep -vxE "libandroidx.graphics.path.so|libimage_processing_util_jni.so|libsurface_util_jni.so" | grep -q .'
  badging="$("$AAPT2" dump badging "$apk" 2>/dev/null | sed -n 1p)"
  echo "  info  $badging"
done
exit $fail
