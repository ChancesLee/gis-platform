#!/bin/sh
set -e

mkdir -p "${GIS_DATA_ROOT:-/data/gis-platform}/raw/vector"
mkdir -p "${GIS_DATA_ROOT:-/data/gis-platform}/raw/3dtiles"
mkdir -p "${GIS_DATA_ROOT:-/data/gis-platform}/processed/vector"
mkdir -p "${GIS_DATA_ROOT:-/data/gis-platform}/public/3dtiles"
mkdir -p "${GIS_DATA_ROOT:-/data/gis-platform}/postgis/data"

docker compose -f docker-compose.offline.yml up -d
docker compose -f docker-compose.offline.yml ps
