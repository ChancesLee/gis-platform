#!/bin/sh
set -e

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."

read_env_value() {
  if [ -f .env ]; then
    awk -F= -v key="$1" '$1 == key {print substr($0, index($0, "=") + 1); exit}' .env
  fi
}

GIS_API_PORT_VALUE="$(read_env_value GIS_API_PORT)"
GIS_API_PORT_VALUE="${GIS_API_PORT_VALUE:-8080}"
GIS_HEALTH_CHECK_URL_VALUE="$(read_env_value GIS_HEALTH_CHECK_URL)"
GIS_OBJECT_PROXY_URL_PREFIX_VALUE="$(read_env_value GIS_OBJECT_PROXY_URL_PREFIX)"

HEALTH_URLS=""
if [ -n "$GIS_HEALTH_CHECK_URL_VALUE" ]; then
  HEALTH_URLS="$GIS_HEALTH_CHECK_URL_VALUE"
fi
if [ -n "$GIS_OBJECT_PROXY_URL_PREFIX_VALUE" ]; then
  PROXY_BASE="${GIS_OBJECT_PROXY_URL_PREFIX_VALUE%/api/gis/objects}"
  HEALTH_URLS="$HEALTH_URLS $PROXY_BASE/actuator/health"
fi
HEALTH_URLS="$HEALTH_URLS http://127.0.0.1:$GIS_API_PORT_VALUE/actuator/health http://localhost:$GIS_API_PORT_VALUE/actuator/health"

if [ ! -f docker-compose.offline.yml ]; then
  echo "ERROR: 缺少 docker-compose.offline.yml。请确认已完整上传 deploy 目录。"
  exit 1
fi

docker compose -f docker-compose.offline.yml ps
docker exec gdal ogrinfo --version
docker exec gdal sh -lc 'ogrinfo --formats | grep -i PGeo'
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --help'

i=1
while [ "$i" -le 60 ]; do
  GIS_API_STATE="$(docker inspect -f 'status={{.State.Status}}, restarting={{.State.Restarting}}, exitCode={{.State.ExitCode}}' gis-api 2>/dev/null || true)"
  if [ -n "$GIS_API_STATE" ]; then
    echo "gis-api 状态: $GIS_API_STATE"
  fi
  for HEALTH_URL in $HEALTH_URLS; do
    if HEALTH_BODY="$(curl -fsS "$HEALTH_URL")"; then
      echo "gis-api 健康检查成功: $HEALTH_URL"
      echo "$HEALTH_BODY"
      exit 0
    fi
  done
  echo "等待 gis-api 健康检查: $i/60"
  sleep 2
  i=$((i + 1))
done

echo "ERROR: gis-api 健康检查失败，已尝试: $HEALTH_URLS"
docker inspect -f 'gis-api 状态: {{.State.Status}}, restarting={{.State.Restarting}}, exitCode={{.State.ExitCode}}, error={{.State.Error}}' gis-api || true
docker logs --tail 120 gis-api || true
exit 1
