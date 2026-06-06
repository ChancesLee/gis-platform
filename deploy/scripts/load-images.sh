#!/bin/sh
set -e

docker load -i images/gis-api_1.0.0.tar
docker load -i images/gdal-mdb_1.0.0.tar
docker load -i images/osgb-converter_1.0.tar
docker load -i images/minio_latest.tar
docker load -i images/mysql_8.4.tar
docker load -i images/nginx_1.27-alpine.tar
docker load -i images/postgis_15-3.3.tar
docker images
