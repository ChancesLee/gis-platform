#!/bin/sh
set -e

docker compose -f docker-compose.offline.yml ps
docker exec gdal ogrinfo --version
docker exec gdal sh -lc 'ogrinfo --formats | grep -i PGeo'
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && ./target/release/_3dtile --help'
docker exec mysql mysqladmin ping -uroot -p"${MYSQL_PASSWORD:-123456}"
docker exec postgis pg_isready -U "${POSTGIS_USER:-postgres}" -d "${POSTGIS_DB:-gisdb}"
curl -f "http://127.0.0.1:${MINIO_API_PORT:-9000}/minio/health/live"
curl -f "http://127.0.0.1:${GIS_NGINX_PORT:-8090}/"
curl -f "http://127.0.0.1:${GIS_API_PORT:-8080}/actuator/health"
