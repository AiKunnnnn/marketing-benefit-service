#!/bin/sh
set -eu
PROJECT_ROOT=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)
ENV_FILE="$PROJECT_ROOT/.env"
if [ "${1-}" = '--env-file' ]; then
    if [ "$#" -lt 3 ]; then
        echo 'Usage: scripts/with-env.sh [--env-file path] command [args...]' >&2
        exit 1
    fi
    case "$2" in
        /*) ENV_FILE="$2" ;;
        *) ENV_FILE="$PROJECT_ROOT/$2" ;;
    esac
    shift 2
fi
if [ ! -f "$ENV_FILE" ]; then
    echo "Missing environment file: $ENV_FILE" >&2
    exit 1
fi
if [ "$#" -eq 0 ]; then
    echo 'Usage: scripts/with-env.sh [--env-file path] command [args...]' >&2
    exit 1
fi
# .env is a trusted local shell-assignment file, never a downloaded script.
set -a
. "$ENV_FILE"
set +a
cd "$PROJECT_ROOT"
exec "$@"
