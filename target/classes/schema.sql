CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE IF NOT EXISTS gis_import_task (
    id VARCHAR(64) PRIMARY KEY,
    data_category VARCHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(1000) NOT NULL,
    file_md5 VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    message TEXT,
    total_count INTEGER DEFAULT 0,
    success_count INTEGER DEFAULT 0,
    fail_count INTEGER DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE gis_import_task ADD COLUMN IF NOT EXISTS file_md5 VARCHAR(32);

COMMENT ON TABLE gis_import_task IS 'GIS导入任务表';
COMMENT ON COLUMN gis_import_task.id IS '导入任务ID';
COMMENT ON COLUMN gis_import_task.data_category IS '数据类别，如VECTOR';
COMMENT ON COLUMN gis_import_task.file_name IS '原始上传文件名';
COMMENT ON COLUMN gis_import_task.file_path IS '原始文件对象存储路径';
COMMENT ON COLUMN gis_import_task.file_md5 IS '原始文件MD5';
COMMENT ON COLUMN gis_import_task.status IS '任务状态：WAITING、PARSING、SUCCESS、FAILED';
COMMENT ON COLUMN gis_import_task.message IS '任务执行消息或错误信息';
COMMENT ON COLUMN gis_import_task.total_count IS '总记录数，预留字段';
COMMENT ON COLUMN gis_import_task.success_count IS '成功记录数，预留字段';
COMMENT ON COLUMN gis_import_task.fail_count IS '失败记录数，预留字段';
COMMENT ON COLUMN gis_import_task.create_time IS '创建时间';
COMMENT ON COLUMN gis_import_task.update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS gis_layer (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    layer_name VARCHAR(255) NOT NULL,
    layer_code VARCHAR(255) NOT NULL,
    geom_type VARCHAR(64),
    srid INTEGER DEFAULT 4326,
    table_name VARCHAR(255) DEFAULT 'gis_feature',
    feature_count INTEGER DEFAULT 0,
    minx NUMERIC(20,10),
    miny NUMERIC(20,10),
    maxx NUMERIC(20,10),
    maxy NUMERIC(20,10),
    style_json TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE gis_layer IS '二维图层元数据表';
COMMENT ON COLUMN gis_layer.id IS '图层ID';
COMMENT ON COLUMN gis_layer.task_id IS '导入任务ID';
COMMENT ON COLUMN gis_layer.layer_name IS '源数据图层名称';
COMMENT ON COLUMN gis_layer.layer_code IS '图层编码，当前使用图层名称';
COMMENT ON COLUMN gis_layer.geom_type IS '几何类型，如Point、MultiLineString、MultiPolygon';
COMMENT ON COLUMN gis_layer.srid IS '空间参考ID';
COMMENT ON COLUMN gis_layer.table_name IS '空间要素存储表名';
COMMENT ON COLUMN gis_layer.feature_count IS '已导入空间要素数量';
COMMENT ON COLUMN gis_layer.minx IS '图层最小经度';
COMMENT ON COLUMN gis_layer.miny IS '图层最小纬度';
COMMENT ON COLUMN gis_layer.maxx IS '图层最大经度';
COMMENT ON COLUMN gis_layer.maxy IS '图层最大纬度';
COMMENT ON COLUMN gis_layer.style_json IS '图层样式JSON';
COMMENT ON COLUMN gis_layer.status IS '发布状态';
COMMENT ON COLUMN gis_layer.create_time IS '创建时间';

CREATE TABLE IF NOT EXISTS gis_feature (
    id VARCHAR(64) PRIMARY KEY,
    layer_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(255),
    properties JSONB,
    geom geometry(Geometry, 4326),
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE gis_feature IS '二维空间要素表';
COMMENT ON COLUMN gis_feature.id IS '要素ID';
COMMENT ON COLUMN gis_feature.layer_id IS '图层ID，对应gis_layer.id';
COMMENT ON COLUMN gis_feature.source_id IS '源数据要素ID';
COMMENT ON COLUMN gis_feature.properties IS '要素属性JSON';
COMMENT ON COLUMN gis_feature.geom IS '空间几何，SRID 4326';
COMMENT ON COLUMN gis_feature.create_time IS '创建时间';

CREATE INDEX IF NOT EXISTS idx_gis_feature_layer_id ON gis_feature(layer_id);
CREATE INDEX IF NOT EXISTS idx_gis_feature_geom ON gis_feature USING GIST(geom);
CREATE UNIQUE INDEX IF NOT EXISTS uk_gis_import_task_success_md5
    ON gis_import_task(data_category, file_md5)
    WHERE status = 'SUCCESS' AND file_md5 IS NOT NULL;

COMMENT ON INDEX idx_gis_feature_layer_id IS '图层ID普通索引';
COMMENT ON INDEX idx_gis_feature_geom IS '空间几何GIST索引';

CREATE TABLE IF NOT EXISTS gis_3d_dataset (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64),
    name VARCHAR(255) NOT NULL,
    data_type VARCHAR(32) NOT NULL,
    raw_path VARCHAR(1000),
    raw_md5 VARCHAR(32),
    tileset_path VARCHAR(1000) NOT NULL,
    tileset_url VARCHAR(1000) NOT NULL,
    center_lon NUMERIC(20,10),
    center_lat NUMERIC(20,10),
    center_height NUMERIC(20,4),
    height_offset NUMERIC(20,4),
    status VARCHAR(32) NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE gis_3d_dataset ADD COLUMN IF NOT EXISTS raw_md5 VARCHAR(32);

COMMENT ON TABLE gis_3d_dataset IS '三维数据集元数据表';
COMMENT ON COLUMN gis_3d_dataset.id IS '三维数据集ID';
COMMENT ON COLUMN gis_3d_dataset.task_id IS '关联任务ID，预留字段';
COMMENT ON COLUMN gis_3d_dataset.name IS '数据集名称';
COMMENT ON COLUMN gis_3d_dataset.data_type IS '三维数据类型，如3DTILES、OSGB';
COMMENT ON COLUMN gis_3d_dataset.raw_path IS '原始文件对象存储路径';
COMMENT ON COLUMN gis_3d_dataset.raw_md5 IS '原始文件MD5';
COMMENT ON COLUMN gis_3d_dataset.tileset_path IS 'tileset.json本地或对象存储路径';
COMMENT ON COLUMN gis_3d_dataset.tileset_url IS 'tileset.json访问URL';
COMMENT ON COLUMN gis_3d_dataset.center_lon IS '中心点经度';
COMMENT ON COLUMN gis_3d_dataset.center_lat IS '中心点纬度';
COMMENT ON COLUMN gis_3d_dataset.center_height IS '中心点高度';
COMMENT ON COLUMN gis_3d_dataset.height_offset IS '高度偏移量';
COMMENT ON COLUMN gis_3d_dataset.status IS '发布状态';
COMMENT ON COLUMN gis_3d_dataset.create_time IS '创建时间';
CREATE UNIQUE INDEX IF NOT EXISTS uk_gis_3d_dataset_published_md5
    ON gis_3d_dataset(raw_md5)
    WHERE status = 'PUBLISHED' AND raw_md5 IS NOT NULL;
