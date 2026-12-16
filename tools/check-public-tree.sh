#!/usr/bin/env bash
# Fail if this tree would publish secrets, home paths, or a personal commit mailbox.
set -euo pipefail
cd "$(dirname "$0")/.."

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  echo "error: not a git repository" >&2
  exit 1
fi

fail=0
count=0

echo "Checking public tree..."

while IFS= read -r f; do
  [ -z "$f" ] && continue
  count=$((count + 1))
  base="${f##*/}"
  case "$f" in
    keystore.properties|local.properties|google-services.json|credentials.json|\
    */keystore.properties|*/local.properties|*/google-services.json|*/credentials.json|\
    keystore/*|.idea/*|.cursor/*|.gradle/*|*/build/*|HANDOFF.md|tools/scenarios-from-mindspace/*)
      echo "BLOCKED: $f"; fail=1; continue ;;
  esac
  case "$base" in
    keystore.properties|local.properties|google-services.json|credentials.json)
      echo "BLOCKED: $f"; fail=1; continue ;;
  esac
  case "$f" in
    *.jks|*.keystore|*.p12|*.pem|*.apk|*.aab)
      echo "BLOCKED: $f"; fail=1; continue ;;
  esac
done < <(git ls-files)

content_hits="$(
  git grep -n -I -E \
    '/Users/[^/[:space:]]+/|/Volumes/[^/[:space:]]+/|192\.168\.[0-9]+\.[0-9]+|10\.[0-9]+\.[0-9]+\.[0-9]+|BEGIN (RSA |OPENSSH )?PRIVATE KEY|AKIA[0-9A-Z]{16}|find-generic-password|[A-Za-z0-9._%+-]+@(gmail|yandex|mail|icloud)\.(com|ru)\b' \
    -- . \
    ':!tools/check-public-tree.sh' \
    ':!app/src/test/java/app/notex/sync/S3SignerTest.kt' \
    || true
)"

if [ -n "$content_hits" ]; then
  filtered="$(
    printf '%s\n' "$content_hits" | grep -v -E \
      '10\.0\.2\.2|127\.0\.0\.1' \
      || true
  )"
  if [ -n "$filtered" ]; then
    echo "BLOCKED content matches:"
    printf '%s\n' "$filtered"
    fail=1
  fi
fi

bad_authors="$(
  git log --format='%ae%n%ce' | sort -u | grep -vE '@users\.noreply\.github\.com$' || true
)"
if [ -n "$bad_authors" ]; then
  echo "BLOCKED commit author/committer emails (use GitHub noreply):"
  printf '%s\n' "$bad_authors"
  fail=1
fi

echo "Scanned $count paths."
if [ "$fail" -ne 0 ]; then
  echo "Public tree check FAILED."
  exit 1
fi
echo "Public tree check OK."
