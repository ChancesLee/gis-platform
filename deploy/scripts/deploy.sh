#!/bin/sh
set -e

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."

if [ ! -f .env ]; then
  echo "ERROR: 缺少 .env。请先执行 cp .env.example .env，并按服务器实际地址修改数据库、MinIO配置。"
  exit 1
fi

read_env_value() {
  awk -F= -v key="$1" '$1 == key {print substr($0, index($0, "=") + 1); exit}' .env
}

check_required_env() {
  key="$1"
  value="$(read_env_value "$key")"
  if [ -z "$value" ]; then
    echo "ERROR: .env 缺少 $key。"
    exit 1
  fi
  case "$value" in
    *现有*|*内网服务器IP*|*强账号*|*强密码*)
      echo "ERROR: .env 的 $key 还是示例值：$value。请改成真实服务器配置。"
      exit 1
      ;;
  esac
}

check_required_env GIS_OBJECT_PROXY_URL_PREFIX
check_required_env MYSQL_HOST
check_required_env MYSQL_PASSWORD
check_required_env POSTGIS_HOST
check_required_env POSTGIS_PASSWORD
check_required_env MINIO_ENDPOINT
check_required_env MINIO_ACCESS_KEY
check_required_env MINIO_SECRET_KEY

sh scripts/load-images.sh
sh scripts/start.sh
sh scripts/check.sh
