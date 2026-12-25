#!/usr/bin/env bash
set -euo pipefail

image=${1:?Укажите имя образа}
tests=$(dirname "$0")
work=$(mktemp -d)
container=$(docker run -d --read-only --tmpfs /tmp:rw,noexec,nosuid,size=16m \
  --cap-drop ALL -p 127.0.0.1::8080 "$image")

cleanup() {
  docker rm -f "$container" >/dev/null
  rm "$work/sample.jar"
  rmdir "$work"
}
trap cleanup EXIT

docker cp "$container:/app/jar-check.jar" "$work/sample.jar"
api_address=$(docker port "$container" 8080/tcp)
API_PORT="${api_address##*:}" TEST_JAR="$work/sample.jar" python3 "$tests/e2e.py"
