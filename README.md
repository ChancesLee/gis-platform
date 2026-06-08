# GIS Platform

本项目是GIS数据处理MVP。

## 本地容器职责

- `gis-api`：上传、任务、调用GDAL、写PostGIS、提供接口。
- `gdal`：执行`ogrinfo/ogr2ogr`。
- `osgb-converter`：执行OSGB到`3D Tiles`转换。
- `minio`：保存上传原始文件、转换结果文件和三维瓦片对象。
- `mysql`：持久化导入任务、二维图层元数据、三维数据集元数据。
- `postgis`：临时持久化二维空间要素，后续可替换达梦。

## 本地临时工作目录

```text
/Users/leebylee/Docker/gis-platform/work
```

转换容器内使用：

```text
/data/work
```

生产语义：

```text
MinIO = 持久文件层
GIS_WORK_ROOT = 本机临时工作目录，只给转换容器读写，不作为生产共享文件服务器
MySQL = 元数据持久化主库
PostGIS = 二维空间要素临时库，后续替换达梦
动态数据源 = master(MySQL) + spatial(PostGIS/达梦)
ORM = MyBatis-Plus + dynamic-datasource
```

## 数据库初始化

应用不再自动执行旧的`schema.sql`。本地`docker-compose.local.yml`首次创建MySQL/PostGIS数据卷时会挂载并执行：

```text
src/main/resources/db/mysql-schema.sql
src/main/resources/db/postgis-spatial-schema.sql
```

如果数据卷已存在，Docker不会重跑初始化脚本，需要手动执行上述SQL。

数据源分工：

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

## 性能与可用性现状

- 二维要素入库按`GeoJSONSeq`流式读取，批量写入`gis_feature`，当前每批500条。
- 三维目录上传到MinIO时流式遍历文件，不把全目录文件列表一次性加载到内存。
- 本机OSGB目录复制使用流式遍历，降低大目录导入时的内存峰值。
- 断点续传`complete`会在成功、失败或重复完成后释放会话锁，避免长时间运行时锁对象堆积。
- `gis_feature`已有`layer_id`普通索引和`geom` GIST空间索引，bbox查询走空间索引。

达梦切换点：

```text
application.yml:
  spring.datasource.dynamic.datasource.spatial

src/main/resources/mapper/SpatialFeatureMapper.xml:
  ST_GeomFromGeoJSON
  ST_AsGeoJSON
  ST_MakeEnvelope
  geom && envelope
```

## 常用接口

一体化前端：

```text
http://localhost:8080/
```

页面支持二维/三维分区上传、单文件上传、批量上传、上传进度、处理等待进度和结果链接展示。

前端源码已拆到：

```text
frontend
```

前后端分离开发：

```bash
cd frontend
npm install
npm run dev
```

默认访问：

```text
http://localhost:5173
```

Vite 会把`/api`和`/actuator`代理到`http://localhost:8080`。

一体化部署构建：

```bash
cd frontend
npm run build
```

构建产物输出到`src/main/resources/static`，继续由Spring Boot静态资源发布。构建配置不清空`static`目录，保留离线`vendor`资源。

上传MDB或包含MDB的zip：

```bash
curl -F "file=@demo.mdb" http://localhost:8080/api/gis/vector/import
curl -F "file=@mdbs.zip" http://localhost:8080/api/gis/vector/import
```

批量上传MDB或包含MDB的zip：

```bash
curl -F "files=@a.mdb" -F "files=@b.zip" http://localhost:8080/api/gis/vector/import-batch
```

查询图层：

```bash
curl http://localhost:8080/api/gis/layers
```

按范围查要素：

```bash
curl "http://localhost:8080/api/gis/layers/{layerId}/features?bbox=116,39,117,40"
```

上传三维zip，自动识别3D Tiles或OSGB：

```bash
curl -F "file=@tiles.zip" http://localhost:8080/api/gis/3d-datasets/import
```

压缩包内存在`tileset.json`时按3D Tiles发布，存在`.osgb`时按OSGB转换发布。

批量上传三维zip：

```bash
curl -F "files=@tiles.zip" -F "files=@osgb.zip" http://localhost:8080/api/gis/3d-datasets/import-batch
```

上传OSGB zip并转换发布：

```bash
curl -F "file=@osgb.zip" http://localhost:8080/api/gis/3d-datasets/import-osgb
```

导入本机OSGB目录并转换发布：

```bash
curl -H "Content-Type: application/json" \
  -d '{"path":"/Users/leebylee/项目资料/监测成果展示系统/3d/Data/Tile_+006_+003"}' \
  http://localhost:8080/api/gis/3d-datasets/import-osgb-path
```

如果`gis-api`运行在Docker里，本机目录必须挂载到`gis-api`容器。`docker-compose.local.yml`已只读挂载：

```text
/Users/leebylee/项目资料 -> /Users/leebylee/项目资料
```

三维发布地址：

```text
http://localhost:8080/api/gis/objects/3dtiles/{datasetId}/tileset.json
```

## 本地启动

已有容器可直接用：

```text
gdal
mysql
postgis
minio
osgb-converter
```

项目本地运行时会调用：

```bash
docker exec gdal ogrinfo ...
docker exec gdal ogr2ogr ...
docker exec osgb-converter /bin/bash -lc "cd /3dtiles && export LD_LIBRARY_PATH=./lib && ./target/release/_3dtile --format osgb --input ... --output ..."
```

## OSGB转换

OSGB转换使用`winner1/3dtiles:1.0`容器。输入目录会先复制到本机临时目录：

```text
/Users/leebylee/Docker/gis-platform/work/raw/osgb/{datasetId}
```

转换结果输出到：

```text
/Users/leebylee/Docker/gis-platform/work/public/3dtiles/{datasetId}
```

转换成功后必须存在：

```text
/Users/leebylee/Docker/gis-platform/work/public/3dtiles/{datasetId}/tileset.json
```

`public/3dtiles`只是本机转换临时目录，不作为对外静态发布目录。

转换完成后，结果会上传到MinIO：

```text
3dtiles/{datasetId}/tileset.json
3dtiles/{datasetId}/Data/...
```

原始文件会上传到MinIO：

```text
raw/osgb/{datasetId}/...
raw/vector/{taskId}/source.mdb
processed/vector/{taskId}/{layer}.geojsonl
```

如果原始OSGB缺少坐标信息、根节点结构异常或模型过大，转换可能失败。失败记录会写入`gis_3d_dataset`，状态为`FAILED`。

如果传入的是`Data/Tile_xxx`子目录，服务会自动上溯到包含`metadata.xml`和`Data/`的OSGB根目录再转换。

## MinIO

本地访问：

```text
API: http://localhost:9000
Console: http://localhost:9001
User: minioadmin
Password: minioadmin
Bucket: gis-platform
```

应用会启动时自动创建`gis-platform`桶。三维文件默认走API代理：

```text
GET /api/gis/objects/{objectKey}
```

三维`tilesetUrl`统一返回API代理地址，不再依赖Nginx静态发布。

## 离线部署

离线部署流程、镜像准备、内网启动、更新和排障见：

```text
deploy/docker-compose.offline.yml
deploy/README.md
```
