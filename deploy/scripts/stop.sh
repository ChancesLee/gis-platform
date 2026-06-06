#!/bin/sh
set -e

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."

docker compose -f docker-compose.offline.yml down
