#!/usr/bin/env bash
# Starts the throwaway test sshd on 127.0.0.1:2222 (rebuilds the image if needed).
# Usage: tools/test-sshd/run.sh [start|stop]
set -euo pipefail
cd "$(dirname "$0")"
NAME=lightssh-test-sshd
case "${1:-start}" in
  start)
    docker build -q -t "$NAME" . >/dev/null
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    docker run -d --name "$NAME" -p 127.0.0.1:2222:22 "$NAME" >/dev/null
    for _ in $(seq 1 30); do
      if docker exec "$NAME" sh -c 'nc -z 127.0.0.1 22' 2>/dev/null; then echo "test sshd ready on 127.0.0.1:2222"; exit 0; fi
      sleep 0.5
    done
    echo "test sshd did not start" >&2; docker logs "$NAME" >&2; exit 1 ;;
  stop) docker rm -f "$NAME" >/dev/null 2>&1 || true; echo "stopped" ;;
  *) echo "usage: $0 [start|stop]" >&2; exit 2 ;;
esac
