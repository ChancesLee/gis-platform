# GIS Platform 离线部署

## 适用范围

本目录用于内网Linux离线部署。目标是把外网机器准备好的镜像和`deploy`目录拷贝到内网服务器后，通过Docker Compose启动`gis-api`和转换容器。MySQL、PostGIS、MinIO使用现有外部服务。

## 部署内容

- `gis-api`：Spring Boot接口服务。
- `gdal-worker`：GDAL工具容器，负责`.mdb`转`GeoJSONSeq`。
- `osgb-converter`：OSGB转换容器，负责OSGB转`3D Tiles`。
- 外部`MinIO`：对象存储，保存上传文件和转换结果。
- 外部`MySQL`：持久化任务、图层、三维数据集等元数据。
- 外部`PostGIS/达梦`：保存二维空间要素。

## 目录结构

内网服务器部署包建议保持如下结构：

```text
deploy/
├── docker-compose.offline.yml
├── .env.example
├── .env
├── db/
│   ├── mysql-schema.sql
│   └── postgis-spatial-schema.sql
├── images/
│   ├── gis-api_1.0.0.tar
│   ├── gdal-mdb_1.0.0.tar
│   └── osgb-converter_1.0.tar
└── scripts/
    ├── check.sh
    ├── deploy.sh
    ├── load-images.sh
    ├── start.sh
    └── stop.sh
```

默认临时工作目录：

```text
/data/gis-platform/work
```

`.env`不是仓库自带文件，需要部署时从`.env.example`复制出来：

```bash
cp .env.example .env
```

可在`.env`修改：

```text
GIS_WORK_ROOT=/data/gis-platform/work
GIS_HEALTH_CHECK_URL=http://内网服务器IP:8080/actuator/health
```

`GIS_WORK_ROOT`表示内网服务器上的临时工作目录。容器运行时会把这个目录挂载进去，`gis-api`、`gdal-worker`、`osgb-converter`都能看到同一批临时文件。

例如`.env`写：

```text
GIS_WORK_ROOT=/data/gis-platform/work
```

表示服务器真实目录是：

```text
/data/gis-platform/work
```

容器内使用路径是：

```text
/data/work
```

`GIS_WORK_ROOT`只保存上传后的临时文件、GDAL转换结果、OSGB转换中间结果。不保存数据库数据，不保存MinIO正式对象数据。数据库数据在外部MySQL/PostGIS/达梦里，文件对象在外部MinIO里。

性能与资源注意：

- 二维要素导入采用流式读取和批量入库，空间查询依赖`gis_feature.layer_id`索引和`geom` GIST索引。
- 三维结果和OSGB原始目录上传MinIO时流式遍历目录，避免大目录一次性加载文件清单。
- `GIS_WORK_ROOT`仍会承载上传包、解压文件和转换输出，磁盘容量需要按最大并发导入量预留。

如果服务器没有这个目录，先创建：

```bash
mkdir -p /data/gis-platform/work
```

## 前置条件

内网服务器需要提前安装：

- Docker
- Docker Compose V2，支持`docker compose`
- `curl`，用于执行`scripts/check.sh`

确认当前用户能执行Docker命令：

```bash
docker info
docker compose version
```

注意CPU架构。本地Mac只作为调试环境，最终部署目标按内网Linux常见的`linux/amd64`处理。离线镜像必须是`linux/amd64`，不能直接把Mac ARM64本机构建出来的镜像拿到AMD64 Linux服务器运行。

## 外网准备

外网机器生成：

```bash
mkdir -p deploy/images

# 先按当前代码生成target/gis-platform-1.0.0.jar，再构建接口镜像
docker build --platform linux/amd64 -t gis-platform/gis-api:1.0.0 .
docker save -o deploy/images/gis-api_1.0.0.tar gis-platform/gis-api:1.0.0

docker build --platform linux/amd64 -f Dockerfile.gdal -t gis-platform/gdal-mdb:1.0.0 .
docker save -o deploy/images/gdal-mdb_1.0.0.tar gis-platform/gdal-mdb:1.0.0

docker pull --platform linux/amd64 winner1/3dtiles:1.0
docker save -o deploy/images/osgb-converter_1.0.tar winner1/3dtiles:1.0
```

导出前确认镜像架构：

```bash
docker image inspect gis-platform/gis-api:1.0.0 --format '{{.Os}}/{{.Architecture}}'
docker image inspect gis-platform/gdal-mdb:1.0.0 --format '{{.Os}}/{{.Architecture}}'
docker image inspect winner1/3dtiles:1.0 --format '{{.Os}}/{{.Architecture}}'
```

三条都必须输出：

```text
linux/amd64
```

打包`deploy`目录并传到内网服务器。不要只传`images`目录，`docker-compose.offline.yml`、`db`、`scripts`也必须一起传。

## 内网部署

进入内网服务器的`deploy`目录：

```bash
cp .env.example .env
```

按实际服务器修改`.env`：

```text
GIS_API_PORT=8080
GIS_WORK_ROOT=/data/gis-platform/work
GIS_OBJECT_PROXY_URL_PREFIX=http://内网服务器IP:8080/api/gis/objects
MYSQL_HOST=现有MySQL地址
MYSQL_PASSWORD=现有MySQL密码
POSTGIS_HOST=现有PostGIS地址
POSTGIS_PASSWORD=现有PostGIS密码
MINIO_ENDPOINT=http://现有MinIO地址:9000
MINIO_ACCESS_KEY=强账号
MINIO_SECRET_KEY=强密码
MINIO_AUTO_CREATE_BUCKET=false
```

一键部署：

```bash
sh scripts/deploy.sh
```

`scripts/deploy.sh`会按顺序执行：

```text
1. 检查 .env 必填项，禁止继续使用示例占位值
2. 加载离线镜像
3. 校验镜像必须是 linux/amd64
4. 创建 GIS_WORK_ROOT 临时工作目录
5. 启动 gis-api、gdal-worker、osgb-converter
6. 执行健康检查
```

也可以分步执行：

```bash
sh scripts/load-images.sh
sh scripts/start.sh
sh scripts/check.sh
```

浏览器访问：

```text
API健康检查: http://内网服务器IP:8080/actuator/health
```

## 初始化SQL

外部MySQL/PostGIS需要提前初始化表结构：

```text
deploy/db/mysql-schema.sql
deploy/db/postgis-spatial-schema.sql
```

如果空间库后续切达梦，按`deploy/db/postgis-spatial-schema.sql`语义迁移空间表和空间函数。

## 常用操作

查看容器：

```bash
docker compose -f docker-compose.offline.yml ps
```

查看日志：

```bash
docker logs -f gis-api
```

停止服务：

```bash
sh scripts/stop.sh
```

只重启接口服务：

```bash
docker compose -f docker-compose.offline.yml restart gis-api
```

更新`gis-api`镜像：

```bash
sh scripts/stop.sh
docker load -i images/gis-api_1.0.0.tar
sh scripts/start.sh
sh scripts/check.sh
```

如果镜像tag不变，确认新镜像已覆盖：

```bash
docker image inspect gis-platform/gis-api:1.0.0
```

## 端口

默认对外端口：

```text
gis-api: 8080
```

MySQL、PostGIS/达梦、MinIO端口由现有外部服务提供。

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

`public/3dtiles`只是转换临时输出目录，不对外静态发布。三维`tilesetUrl`统一返回API代理地址。

转换容器命令：

```bash
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --format osgb --input /data/work/raw/osgb/{datasetId} --output /data/work/public/3dtiles/{datasetId}'
```

## MinIO

配置项：

```text
MINIO_ENDPOINT=http://现有MinIO地址:9000
MINIO_ACCESS_KEY=minioadmin
MINIO_SECRET_KEY=minioadmin
MINIO_BUCKET=gis-platform
MINIO_AUTO_CREATE_BUCKET=false
GIS_OBJECT_PROXY_URL_PREFIX=http://内网服务器IP:8080/api/gis/objects
```

存储对象：

```text
raw/vector/{taskId}/source.mdb
processed/vector/{taskId}/{layer}.geojsonl
raw/osgb/{datasetId}/...
raw/3dtiles/{datasetId}/source.zip
3dtiles/{datasetId}/...
```

离线部署默认不自动创建`MINIO_BUCKET`，需提前建桶。三维前端默认通过`GIS_OBJECT_PROXY_URL_PREFIX`访问API代理对象，不要求客户端直连MinIO。

## 排障

`gis-api`无法调用GDAL或OSGB转换：

```bash
docker exec gis-api docker ps
docker exec gdal ogrinfo --version
docker exec osgb-converter /bin/bash -lc 'cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --help'
```

确认`gis-api`已挂载：

```text
/var/run/docker.sock:/var/run/docker.sock
```

MDB无法识别：

```bash
docker exec gdal sh -lc 'ogrinfo --formats | grep -i PGeo'
```

数据库未初始化：

```bash
docker logs mysql
docker logs postgis
```

如果数据目录已存在，初始化SQL不会自动重跑。

3D Tiles无法访问：

```bash
curl -f http://127.0.0.1:8080/actuator/health
```

使用API代理地址：

```text
http://内网服务器IP:8080/api/gis/objects/3dtiles/{datasetId}/tileset.json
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
