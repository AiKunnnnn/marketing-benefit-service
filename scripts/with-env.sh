#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)
if [ ! -f "$PROJECT_ROOT/.env" ]; then
    echo 'Missing .env; run scripts/init-local-env.sh first.' >&2
    exit 1
fi
if [ "$#" -eq 0 ]; then
    echo 'Usage: scripts/with-env.sh command [args...]' >&2
    exit 1
fi
# .env is a trusted local shell-assignment file, never a downloaded script.
set -a
. "$PROJECT_ROOT/.env"
set +a
cd "$PROJECT_ROOT"
exec "$@"
