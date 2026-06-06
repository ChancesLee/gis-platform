# GIS Platform 离线部署

## 部署内容

- `gis-api`：Spring Boot接口服务。
- `gdal-worker`：GDAL工具容器，负责`.mdb`转`GeoJSONSeq`。
- `osgb-converter`：OSGB转换容器，负责OSGB转`3D Tiles`。
- `minio`：对象存储，保存上传文件和转换结果。
- `mysql`：持久化任务、图层、三维数据集等元数据。
- `postgis`：临时保存二维空间要素，后续替代为达梦空间库。
- `gis-nginx`：发布`3D Tiles`。

## 离线镜像

外网机器生成：

```bash
docker save -o deploy/images/gis-api_1.0.0.tar gis-platform/gis-api:1.0.0
docker build -f Dockerfile.gdal -t gis-platform/gdal-mdb:1.0.0 .
docker save -o deploy/images/gdal-mdb_1.0.0.tar gis-platform/gdal-mdb:1.0.0
docker save -o deploy/images/osgb-converter_1.0.tar winner1/3dtiles:1.0
docker save -o deploy/images/minio_latest.tar minio/minio:latest
docker save -o deploy/images/mysql_8.4.tar mysql:8.4
docker save -o deploy/images/nginx_1.27-alpine.tar nginx:1.27-alpine
docker save -o deploy/images/postgis_15-3.3.tar postgis/postgis:15-3.3
```

内网机器加载：

```bash
cp .env.example .env
sh scripts/load-images.sh
sh scripts/start.sh
```

## 目录

默认数据目录：

```text
/data/gis-platform
```

可在`.env`修改：

```text
GIS_DATA_ROOT=/data/gis-platform
```

首次创建MySQL/PostGIS数据卷时会自动执行：

```text
deploy/db/mysql-schema.sql
deploy/db/postgis-spatial-schema.sql
```

如果数据卷已存在，需手动执行上述SQL。

## OSGB转换

接口：

```text
POST /api/gis/3d-datasets/import-osgb
POST /api/gis/3d-datasets/import-osgb-path
```

转换流程：

```text
OSGB zip或本机目录
  -> 临时目录 raw/osgb/{datasetId}
  -> osgb-converter
  -> 临时目录 public/3dtiles/{datasetId}/tileset.json
  -> 上传 MinIO 3dtiles/{datasetId}/...
  -> gis_3d_dataset
  -> API代理MinIO对象
```

转换容器命令：

```bash
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --format osgb --input /data/raw/osgb/{datasetId} --output /data/public/3dtiles/{datasetId}'
```

## MinIO

配置项：

```text
MINIO_ENDPOINT=http://minio:9000
MINIO_ACCESS_KEY=minioadmin
MINIO_SECRET_KEY=minioadmin
MINIO_BUCKET=gis-platform
GIS_OBJECT_PROXY_URL_PREFIX=http://127.0.0.1:8080/api/gis/objects
```

存储对象：

```text
raw/vector/{taskId}/source.mdb
processed/vector/{taskId}/{layer}.geojsonl
raw/osgb/{datasetId}/...
raw/3dtiles/{datasetId}/source.zip
3dtiles/{datasetId}/...
```

## 达梦替换点

当前使用动态数据源：

```text
master  -> MySQL，存 gis_import_task / gis_layer / gis_3d_dataset
spatial -> PostGIS，存 gis_feature
```

后期切达梦时，优先替换`spatial`数据源和`SpatialFeatureMapper.xml`里的空间SQL，把：

- `ST_GeomFromGeoJSON`
- `ST_AsGeoJSON`
- `ST_MakeEnvelope`
- `geometry`

替换为达梦对应空间函数和字段类型。元数据仍走`master` MySQL。
