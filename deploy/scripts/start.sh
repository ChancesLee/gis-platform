#!/bin/sh
set -e

mkdir -p "${GIS_WORK_ROOT:-/data/gis-platform/work}/raw/vector"
mkdir -p "${GIS_WORK_ROOT:-/data/gis-platform/work}/raw/3dtiles"
mkdir -p "${GIS_WORK_ROOT:-/data/gis-platform/work}/raw/osgb"
mkdir -p "${GIS_WORK_ROOT:-/data/gis-platform/work}/processed/vector"
mkdir -p "${GIS_WORK_ROOT:-/data/gis-platform/work}/public/3dtiles"

docker compose -f docker-compose.offline.yml up -d
docker compose -f docker-compose.offline.yml ps
