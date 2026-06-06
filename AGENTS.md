# AGENTS.md

## 项目定位

本项目是 GIS 数据处理与发布服务 MVP。

目标：

- 本地 Mac 先跑通数据处理链路。
- 二维 `.mdb` Personal Geodatabase 通过 GDAL 转换后入库。
- 本地阶段用 PostGIS 代替达梦。
- 后期生产环境支持切换到达梦。
- 三维第一阶段支持 3D Tiles zip 上传，统一通过 API 代理 MinIO 对象发布。
- OSGB 转 3D Tiles 通过 `osgb-converter` 容器扩展。
- 最终支持内网 Linux 离线 Docker Compose 部署。

## 技术栈

- Java 17
- Spring Boot 3.3.6
- Spring Web
- Spring Validation
- Spring Actuator
- MyBatis-Plus
- dynamic-datasource
- MySQL，元数据主库
- PostgreSQL JDBC
- PostGIS 15-3.3，本地阶段空间数据库
- GDAL自定义容器：`gis-platform/gdal-mdb:1.0.0`，基于官方GDAL镜像补充MDB Tools ODBC驱动
- MinIO，用于保存上传原始文件、处理结果文件和三维瓦片对象
- Docker / Docker Compose

## 当前架构

```text
gis-api
  Spring Boot接口服务
  负责上传、任务、调用GDAL、写PostGIS、查询接口

gdal-worker
  GDAL工具容器
  容器名：gdal
  负责 .mdb -> GeoJSONSeq

postgis
  本地空间数据库
  临时代替达梦

mysql
  元数据数据库
  保存导入任务、二维图层、三维数据集

minio
  对象存储服务
  容器名：minio
  负责 raw/vector、processed/vector、raw/osgb、3dtiles 等对象持久化

osgb-converter
  OSGB转换容器
  容器名：osgb-converter
  镜像：winner1/3dtiles:1.0
  负责 OSGB -> 3D Tiles
```

## 本地目录

项目目录：

```text
/Users/leebylee/Idea Projects/gis-platform
```

本地临时工作目录：

```text
/Users/leebylee/Docker/gis-platform/work
```

该目录生产语义是本机临时工作区，不是持久文件服务器。持久文件层是 MinIO，元数据持久层是 MySQL，二维空间要素当前持久层是 PostGIS。

临时工作目录结构：

```text
/Users/leebylee/Docker/gis-platform/work/
├── raw/
│   ├── vector/
│   ├── vector-archives/
│   ├── osgb/
│   └── 3dtiles/
├── processed/
│   └── vector/
├── public/
│   └── 3dtiles/
└── uploads/
```

容器内路径：

```text
gis-api:/work
gdal:/data/work
osgb-converter:/data/work
```

## 容器状态约定

本地容器名固定：

```text
gdal
mysql
postgis
minio
osgb-converter
```

当前挂载：

```text
gdal:
  /Users/leebylee/Docker/gis-platform -> /data

gis-api:
  /Users/leebylee/Docker/gis-platform/work -> /work

postgis:
  /Users/leebylee/Docker/gis-platform/postgis/data -> /var/lib/postgresql/data

osgb-converter:
  /Users/leebylee/Docker/gis-platform -> /data

minio:
  /Users/leebylee/Docker/gis-platform/minio/data -> /data
```

## 业务流程

### 二维 `.mdb` 导入

```text
前端上传 .mdb
  -> gis-api 保存到 raw/vector/{taskId}/source.mdb
  -> gis-api 上传 source.mdb 到 MinIO raw/vector/{taskId}/source.mdb
  -> gis-api 写 gis_import_task
  -> gis-api 调用 gdal 容器 ogrinfo 识别图层
  -> gis-api 调用 gdal 容器 ogr2ogr 转 GeoJSONSeq
  -> 输出 processed/vector/{taskId}/{layer}.geojsonl
  -> gis-api 上传 GeoJSONSeq 到 MinIO processed/vector/{taskId}/{layer}.geojsonl
  -> gis-api 读取 GeoJSONSeq
  -> 写入 PostGIS gis_feature
  -> 更新 gis_layer / gis_import_task
  -> 前端通过图层和 bbox 接口查询 GeoJSON
```

GDAL 调用方式：

```text
docker exec gdal ogrinfo -json PGeo:/data/work/raw/vector/{taskId}/source.mdb

docker exec gdal ogr2ogr \
  -f GeoJSONSeq \
  /data/work/processed/vector/{taskId}/{layer}.geojsonl \
  PGeo:/data/work/raw/vector/{taskId}/source.mdb \
  {layer} \
  -t_srs EPSG:4326
```

### 三维 3D Tiles 发布

```text
前端上传 3dtiles.zip
  -> gis-api 解压到 public/3dtiles/{datasetId}
  -> 检查 tileset.json
  -> gis-api 上传 3D Tiles 文件到 MinIO 3dtiles/{datasetId}/...
  -> 写 gis_3d_dataset
  -> API代理MinIO对象
  -> 前端 Cesium 加载 tilesetUrl
```

### 三维 OSGB 转换发布

```text
前端上传 osgb.zip 或传入本机OSGB目录
  -> gis-api 保存或复制到 raw/osgb/{datasetId}
  -> gis-api 上传原始OSGB到 MinIO raw/osgb/{datasetId}/...
  -> gis-api 调用 osgb-converter 容器
  -> osgb-converter 输出 public/3dtiles/{datasetId}/tileset.json
  -> gis-api 检查 tileset.json
  -> gis-api 上传转换结果到 MinIO 3dtiles/{datasetId}/...
  -> 写 gis_3d_dataset
  -> API代理MinIO对象
  -> 前端 Cesium 加载 tilesetUrl
```

OSGB转换命令：

```text
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --format osgb --input /data/work/raw/osgb/{datasetId} --output /data/work/public/3dtiles/{datasetId}'
```

访问地址：

```text
http://localhost:8080/api/gis/objects/3dtiles/{datasetId}/tileset.json
```

## API

上传 MDB：

```text
POST /api/gis/vector/import
Content-Type: multipart/form-data
file=xxx.mdb
```

查询图层：

```text
GET /api/gis/layers
```

按范围查询要素：

```text
GET /api/gis/layers/{layerId}/features?bbox=minx,miny,maxx,maxy
```

上传 3D Tiles：

```text
POST /api/gis/3d-datasets/import
Content-Type: multipart/form-data
file=tiles.zip
```

上传 OSGB zip：

```text
POST /api/gis/3d-datasets/import-osgb
Content-Type: multipart/form-data
file=osgb.zip
```

导入本机 OSGB 目录：

```text
POST /api/gis/3d-datasets/import-osgb-path
Content-Type: application/json
{"path":"/Users/leebylee/项目资料/监测成果展示系统/3d/Data/Tile_+006_+003"}
```

查询三维数据集：

```text
GET /api/gis/3d-datasets
```

健康检查：

```text
GET /actuator/health
```

## 数据库

当前使用动态数据源：

```text
master:
  MySQL
  gis_import_task
  gis_layer
  gis_3d_dataset

spatial:
  PostgreSQL/PostGIS，后续可切达梦
  gis_feature
```

初始化脚本：

```text
src/main/resources/db/mysql-schema.sql
src/main/resources/db/postgis-spatial-schema.sql
```

核心表：

```text
gis_import_task   导入任务
gis_layer         二维图层元数据
gis_feature       二维空间要素
gis_3d_dataset    三维数据集元数据
```

空间字段：

```text
gis_feature.geom geometry(Geometry, 4326)
```

空间索引：

```text
idx_gis_feature_geom GIST(geom)
```

## 性能与可用性

- 二维要素入库按`GeoJSONSeq`流式读取，批量写入`gis_feature`，当前每批500条。
- 三维目录上传MinIO时流式遍历，不一次性加载全目录文件列表。
- OSGB本机目录复制使用流式遍历，降低大目录导入内存峰值。
- 断点续传`complete`在成功、失败或重复完成后释放会话锁，避免锁对象堆积。
- `gis_feature`已有`layer_id`普通索引和`geom` GIST空间索引，bbox查询走空间索引。

## 达梦切换说明

当前空间Mapper：

```text
src/main/resources/mapper/SpatialFeatureMapper.xml
```

后期切达梦时新增：

```text
DamengSpatialRepository
```

主要替换点：

```text
PostGIS:
  geometry
  ST_GeomFromGeoJSON
  ST_AsGeoJSON
  ST_MakeEnvelope
  GIST index

Dameng:
  ST_GEOMETRY
  dmgeo.ST_GeomFromText / 达梦对应 GeoJSON/WKT 函数
  达梦空间范围查询函数
  达梦空间索引
```

建议保留 Service 层不变，只替换 Repository 实现和 SQL。

## 离线部署

离线部署文件：

```text
deploy/docker-compose.offline.yml
deploy/.env.example
deploy/scripts/load-images.sh
deploy/scripts/start.sh
deploy/scripts/stop.sh
deploy/scripts/check.sh
deploy/README.md
```

离线部署思路：

```text
外网构建镜像
  -> docker save 导出 tar
  -> 打包 deploy 目录
  -> 内网 docker load
  -> 修改 .env
  -> docker compose up -d
```

需要导出的镜像：

```text
gis-platform/gis-api:1.0.0
gis-platform/gdal-mdb:1.0.0
winner1/3dtiles:1.0
```

离线部署默认使用外部 MySQL、PostGIS/达梦、MinIO，不随包导出这些外部服务镜像。

注意：

- Mac 本地是 ARM64。
- 内网 Linux 可能是 AMD64。
- 离线镜像必须按内网服务器架构重新构建或拉取。

## 开发规则

- 中文交流。
- 未明确要求，不执行编译、运行、测试命令。
- 不生成测试类，除非用户明确要求。
- 小范围修改。
- 不重写无关代码。
- Java 类、方法、字段保持 Javadoc 注释。
- Controller 保持轻量。
- 业务逻辑放 Service。
- 数据访问放 Repository/Mapper。
- 后续如引入 MyBatis，按现有项目风格迁移。

## 操作流程

### 本地验证 GDAL

```text
docker exec gdal ogrinfo --version
docker exec gdal sh -lc 'ogrinfo --formats | grep -i PGeo'
```

### 本地验证 MDB

把文件放入：

```text
/Users/leebylee/Docker/gis-platform/work/raw/vector/demo.mdb
```

执行：

```text
docker exec gdal ogrinfo PGeo:/data/work/raw/vector/demo.mdb
```

### 本地验证 PostGIS

```text
docker exec postgis pg_isready -U postgres -d gisdb
```

## 风险点

- `.mdb` 是否可读必须用真实文件验证。
- GDAL PGeo 只读，写回 `.mdb` 不支持。
- OSGB 自动转换依赖 `winner1/3dtiles:1.0`，真实数据可能因坐标信息、根节点结构或数据量失败。
- 当前 `gis-api` 调用 `docker exec gdal`，适合本地 MVP；生产建议改为任务队列或 HTTP worker。
- 当前 MinIO 已作为持久文件层，本机共享目录只作转换临时工作区。
- 当前空间库是 PostGIS，达梦需替换空间数据源和空间SQL。
- 大数据量导入已有批量写入和流式目录遍历，后续瓶颈主要在GDAL转换、MinIO吞吐、数据库批量写入批次和索引维护成本。
