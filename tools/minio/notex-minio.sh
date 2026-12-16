#!/usr/bin/env bash
# Local S3-compatible test storage for NoteX (real MinIO, Chainguard image).
# The secret is NOTEX_MINIO_SECRET. It is never stored in the repo.
set -euo pipefail

NAME="${NOTEX_MINIO_NAME:-notex-minio}"
IMAGE="${NOTEX_MINIO_IMAGE:-cgr.dev/chainguard/minio:latest}"
API_PORT="${NOTEX_MINIO_API_PORT:-19100}"
CONSOLE_PORT="${NOTEX_MINIO_CONSOLE_PORT:-19101}"
KEY="${NOTEX_MINIO_KEY:-notex}"
SECRET="${NOTEX_MINIO_SECRET:-}"
[ -n "$SECRET" ] || { echo "set NOTEX_MINIO_SECRET" >&2; exit 1; }
REGION="${NOTEX_MINIO_REGION:-us-east-1}"
ENDPOINT="http://127.0.0.1:${API_PORT}"

s3() {
  # s3 METHOD PATH [curl args...]; PATH is /bucket/key (already URL-encoded).
  local method="$1" path="$2"; shift 2
  curl -sS --fail-with-body -X "$method" \
    --aws-sigv4 "aws:amz:${REGION}:s3" --user "${KEY}:${SECRET}" \
    "$@" "${ENDPOINT}${path}"
}

urlencode() { python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1]))' "$1"; }

case "${1:-status}" in
  up)
    if docker ps -a --format '{{.Names}}' | grep -qx "$NAME"; then
      docker start "$NAME" >/dev/null
    else
      docker run -d --name "$NAME" --restart unless-stopped \
        -p "${API_PORT}:9000" -p "${CONSOLE_PORT}:9001" \
        -e MINIO_ROOT_USER="$KEY" -e MINIO_ROOT_PASSWORD="$SECRET" \
        -v notex-minio-data:/data "$IMAGE" server /data --console-address :9001 >/dev/null
    fi
    for _ in $(seq 1 30); do
      curl -fsS "${ENDPOINT}/minio/health/live" >/dev/null 2>&1 && { echo "up ${ENDPOINT}"; exit 0; }
      sleep 1
    done
    echo "MinIO did not become healthy" >&2; exit 1
    ;;
  down) docker stop "$NAME" >/dev/null && echo "stopped" ;;
  status)
    docker ps --filter "name=^${NAME}$" --format '{{.Names}} {{.Image}} {{.Status}} {{.Ports}}'
    curl -fsS "${ENDPOINT}/minio/health/live" >/dev/null && echo "healthy ${ENDPOINT}"
    ;;
  mb) s3 PUT "/$2" -o /dev/null && echo "bucket $2" ;;
  rb-force)
    for k in $("$0" keys "$2"); do s3 DELETE "/$2/$(urlencode "$k")" -o /dev/null; done
    s3 DELETE "/$2" -o /dev/null || true
    ;;
  put) s3 PUT "/$2/$(urlencode "$3")" --data-binary "@$4" -o /dev/null && echo "put $2/$3" ;;
  get) s3 GET "/$2/$(urlencode "$3")" ;;
  ls)
    s3 GET "/$2?list-type=2&prefix=$(urlencode "${3:-}")" | python3 -c '
import sys, xml.etree.ElementTree as ET
ns = {"s": "http://s3.amazonaws.com/doc/2006-03-01/"}
root = ET.fromstring(sys.stdin.read())
for c in root.findall("s:Contents", ns):
    print(c.find("s:Size", ns).text.rjust(7), c.find("s:Key", ns).text)
'
    ;;
  keys)
    s3 GET "/$2?list-type=2&prefix=$(urlencode "${3:-}")" | python3 -c '
import sys, xml.etree.ElementTree as ET
ns = {"s": "http://s3.amazonaws.com/doc/2006-03-01/"}
for c in ET.fromstring(sys.stdin.read()).findall("s:Contents", ns):
    print(c.find("s:Key", ns).text)
'
    ;;
  *)
    echo "usage: $0 up|down|status|mb BUCKET|rb-force BUCKET|put BUCKET KEY FILE|get BUCKET KEY|ls BUCKET [PREFIX]" >&2
    exit 2
    ;;
esac
