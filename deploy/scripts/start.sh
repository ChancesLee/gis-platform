#!/bin/sh
set -e

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."

if [ ! -f .env ]; then
  echo "ERROR: 缺少 .env。请先执行 cp .env.example .env，并按服务器实际地址修改数据库、MinIO配置。"
  exit 1
fi
if [ ! -f docker-compose.offline.yml ]; then
  echo "ERROR: 缺少 docker-compose.offline.yml。请确认已完整上传 deploy 目录。"
  exit 1
fi

read_env_value() {
  awk -F= -v key="$1" '$1 == key {print substr($0, index($0, "=") + 1); exit}' .env
}

GIS_WORK_ROOT_VALUE="$(read_env_value GIS_WORK_ROOT)"
GIS_WORK_ROOT_VALUE="${GIS_WORK_ROOT_VALUE:-/data/gis-platform/work}"

mkdir -p "$GIS_WORK_ROOT_VALUE/raw/vector"
mkdir -p "$GIS_WORK_ROOT_VALUE/raw/3dtiles"
mkdir -p "$GIS_WORK_ROOT_VALUE/raw/osgb"
mkdir -p "$GIS_WORK_ROOT_VALUE/processed/vector"
mkdir -p "$GIS_WORK_ROOT_VALUE/public/3dtiles"
mkdir -p "$GIS_WORK_ROOT_VALUE/raw/vector-archives"

docker compose -f docker-compose.offline.yml up -d
docker compose -f docker-compose.offline.yml ps
