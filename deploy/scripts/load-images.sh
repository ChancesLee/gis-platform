#!/bin/sh
set -e

SCRIPT_DIR="$(CDPATH= cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."

check_image_arch() {
  image="$1"
  arch="$(docker image inspect "$image" --format '{{.Os}}/{{.Architecture}}')"
  if [ "$arch" != "linux/amd64" ]; then
    echo "ERROR: $image 架构是 $arch，不是 linux/amd64。请在外网机器按 linux/amd64 重新构建或拉取后再 docker save。"
    exit 1
  fi
}

for image_file in images/gis-api_1.0.0.tar images/gdal-mdb_1.0.0.tar images/osgb-converter_1.0.tar; do
  if [ ! -f "$image_file" ]; then
    echo "ERROR: 缺少镜像文件: $image_file。请确认已完整上传 deploy 目录。"
    exit 1
  fi
done

docker load -i images/gis-api_1.0.0.tar
check_image_arch gis-platform/gis-api:1.0.0

docker load -i images/gdal-mdb_1.0.0.tar
check_image_arch gis-platform/gdal-mdb:1.0.0

docker load -i images/osgb-converter_1.0.tar
check_image_arch winner1/3dtiles:1.0

docker images
