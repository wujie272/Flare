#!/usr/bin/env bash
# Phase 0 connectivity probe for the xHamster platform module.
#
# Answers one question: can a plain HTTP client (the same class of request Ktor sends)
# reach the pages this module parses? Nothing here talks to the app; run it before
# writing more parser code.
#
#   ./probe.sh                     # uses the default host
#   VIDEO_URL='https://.../videos/x-123' ./probe.sh
#   OUT=./fixtures ./probe.sh      # keep the HTML for test fixtures
#
# Exit code 0 = all checks passed, 1 = at least one failed, 2 = missing tool.

set -uo pipefail

OUT="${OUT:-${TMPDIR:-${XDG_CACHE_HOME:-/tmp}}/xhamster-probe}"
BASE="${BASE:-https://www.xhamster.com}"
UA="${UA:-Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36}"

command -v curl >/dev/null || { echo "curl is required" >&2; exit 2; }

mkdir -p "$OUT" 2>/dev/null || { OUT="./xhamster-probe-out"; mkdir -p "$OUT" || { echo "cannot create output dir" >&2; exit 2; }; }
pass=0
fail=0

note() { printf '  %s\n' "$*"; }
ok()   { pass=$((pass + 1)); printf '  \033[32mPASS\033[0m %s\n' "$*"; }
bad()  { fail=$((fail + 1)); printf '  \033[31mFAIL\033[0m %s\n' "$*"; }

# fetch <name> <url> -> writes $OUT/<name>.html, echoes the status code
fetch() {
  local name="$1" url="$2"
  curl -sS -L --compressed --max-time 30 \
    -A "$UA" \
    -H "Referer: $BASE/" \
    -H 'Accept: text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8' \
    -H 'Accept-Language: en-US,en;q=0.9' \
    -o "$OUT/$name.html" \
    -w '%{http_code}' \
    "$url" 2>"$OUT/$name.err" || echo "000"
}

# challenged <file> -> 0 when the body looks like a bot wall instead of real content
challenged() {
  grep -qiE 'just a moment|cf-challenge|attention required|enable javascript and cookies|cf_chl_opt|/cdn-cgi/challenge-platform' "$1"
}

# check_page <name> <label> <url> <required-regex> [<required-regex>...]
check_page() {
  local name="$1" label="$2" url="$3"
  shift 3
  printf '\n[%s]\n' "$label"
  note "GET $url"
  local code
  code="$(fetch "$name" "$url")"
  local body="$OUT/$name.html"

  if [ "$code" != "200" ]; then
    bad "HTTP $code"
    [ -s "$body" ] && challenged "$body" && note "body matches a bot wall (Cloudflare?)"
    return
  fi
  ok "HTTP 200 ($(wc -c <"$body" | tr -d ' ') bytes)"

  if challenged "$body"; then
    bad "challenge / bot wall markers present"
    return
  fi

  local pattern
  for pattern in "$@"; do
    if grep -qE -- "$pattern" "$body"; then
      ok "found: $pattern"
    else
      bad "missing: $pattern"
    fi
  done
}

printf '=============================================\n'
printf ' xHamster probe — %s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
printf ' output: %s\n' "$OUT"
printf '=============================================\n'

check_page home "home listing" "$BASE/" 'id="initials-script"' 'videoThumbProps' 'window\.initials'
check_page newest "newest listing" "$BASE/newest" 'videoThumbProps'
check_page newest2 "newest page 2 (path pagination)" "$BASE/newest/2" 'videoThumbProps'
check_page best "best listing" "$BASE/best" 'videoThumbProps'
check_page search "search" "$BASE/search?q=test" 'videoThumbProps|searchResult'

# Detail page: pick a real video path from whatever listing answered.
if [ -z "${VIDEO_URL:-}" ]; then
  for candidate in "$OUT/newest.html" "$OUT/home.html" "$OUT/best.html"; do
    [ -s "$candidate" ] || continue
    slug="$(grep -oE '/videos/[A-Za-z0-9._-]+-[0-9]+' "$candidate" | head -1)"
    if [ -n "$slug" ]; then
      VIDEO_URL="$BASE$slug"
      break
    fi
  done
fi

if [ -n "${VIDEO_URL:-}" ]; then
  check_page detail "video detail + stream" "$VIDEO_URL" 'og:image|og:title'
  printf '\n[HLS manifest]\n'
  manifests="$(grep -oE 'https?://[^"'"'"'[:space:]]*\.m3u8' "$OUT/detail.html" 2>/dev/null | sort -u)"
  if [ -n "$manifests" ]; then
    ok "$(printf '%s\n' "$manifests" | wc -l | tr -d ' ') manifest(s)"
    printf '%s\n' "$manifests" | sed 's/^/    /' | head -5
    first="$(printf '%s\n' "$manifests" | head -1)"
    printf '\n[manifest fetch]\n'
    mcode="$(curl -sS -o "$OUT/manifest.m3u8" -w '%{http_code}' --max-time 30 \
      -A "$UA" -H "Referer: $BASE/" "$first" || echo 000)"
    if [ "$mcode" = "200" ] && head -1 "$OUT/manifest.m3u8" | grep -q '#EXTM3U'; then
      ok "manifest is a valid HLS playlist"
    else
      bad "manifest fetch failed (HTTP $mcode)"
    fi
  else
    bad "no .m3u8 found in the detail page"
  fi
else
  printf '\n[detail]\n'
  note "skipped: pass VIDEO_URL=<a video page> to probe a specific page"
fi

printf '\n=============================================\n'
printf ' passed: %d   failed: %d\n' "$pass" "$fail"
printf ' fixtures kept in %s\n' "$OUT"
if [ "$fail" -eq 0 ]; then
  printf ' VERDICT: GO — plain HTTP can read the pages the module parses.\n'
  printf '=============================================\n'
  exit 0
fi
printf ' VERDICT: NO-GO — fix the failing checks before writing parser code.\n'
printf '=============================================\n'
exit 1
