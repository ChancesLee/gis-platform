#!/bin/sh
set -e

docker compose -f docker-compose.offline.yml ps
docker exec gdal ogrinfo --version
docker exec gdal sh -lc 'ogrinfo --formats | grep -i PGeo'
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && ./target/release/_3dtile --help'
curl -f "http://127.0.0.1:${GIS_API_PORT:-8080}/actuator/health"
