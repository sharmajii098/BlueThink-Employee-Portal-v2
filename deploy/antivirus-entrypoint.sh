#!/bin/sh
set -eu

if [ "${CLAMAV_NO_FRESHCLAMD:-false}" = "true" ]; then
    exec clamd --config-file=/etc/clamav/clamd.conf
fi

clamd --config-file=/etc/clamav/clamd.conf &
clamd_pid=$!

freshclam --daemon --foreground \
    --config-file=/etc/clamav/freshclam.conf &
freshclam_pid=$!

cleanup() {
    kill "$clamd_pid" "$freshclam_pid" 2>/dev/null || true
    wait "$clamd_pid" "$freshclam_pid" 2>/dev/null || true
}

trap cleanup EXIT
trap 'exit 0' TERM INT

while kill -0 "$clamd_pid" 2>/dev/null &&
      kill -0 "$freshclam_pid" 2>/dev/null; do
    sleep 5
done

exit 1