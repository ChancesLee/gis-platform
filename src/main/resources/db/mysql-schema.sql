CREATE TABLE IF NOT EXISTS gis_import_task (
    id VARCHAR(64) PRIMARY KEY COMMENT '导入任务ID',
    data_category VARCHAR(32) NOT NULL COMMENT '数据类别，如VECTOR',
    file_name VARCHAR(255) NOT NULL COMMENT '原始上传文件名',
    file_path VARCHAR(1000) NOT NULL COMMENT '原始文件对象存储路径',
    file_md5 VARCHAR(32) COMMENT '原始文件MD5',
    status VARCHAR(32) NOT NULL COMMENT '任务状态：WAITING、PARSING、SUCCESS、FAILED',
    message TEXT COMMENT '任务执行消息或错误信息',
    total_count INT DEFAULT 0 COMMENT '总记录数，预留字段',
    success_count INT DEFAULT 0 COMMENT '成功记录数，预留字段',
    fail_count INT DEFAULT 0 COMMENT '失败记录数，预留字段',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_gis_import_task_md5_status (data_category, file_md5, status)
) COMMENT='GIS导入任务表';

CREATE TABLE IF NOT EXISTS gis_layer (
    id VARCHAR(64) PRIMARY KEY COMMENT '图层ID',
    task_id VARCHAR(64) NOT NULL COMMENT '导入任务ID',
    layer_name VARCHAR(255) NOT NULL COMMENT '源数据图层名称',
    layer_code VARCHAR(255) NOT NULL COMMENT '图层编码，当前使用图层名称',
    geom_type VARCHAR(64) COMMENT '几何类型，如Point、MultiLineString、MultiPolygon',
    srid INT DEFAULT 4326 COMMENT '空间参考ID',
    table_name VARCHAR(255) DEFAULT 'gis_feature' COMMENT '空间要素存储表名',
    feature_count INT DEFAULT 0 COMMENT '已导入空间要素数量',
    minx DECIMAL(20,10) COMMENT '图层最小经度',
    miny DECIMAL(20,10) COMMENT '图层最小纬度',
    maxx DECIMAL(20,10) COMMENT '图层最大经度',
    maxy DECIMAL(20,10) COMMENT '图层最大纬度',
    style_json TEXT COMMENT '图层样式JSON',
    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED' COMMENT '发布状态',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_gis_layer_task_id (task_id)
) COMMENT='二维图层元数据表';

CREATE TABLE IF NOT EXISTS gis_3d_dataset (
    id VARCHAR(64) PRIMARY KEY COMMENT '三维数据集ID',
    task_id VARCHAR(64) COMMENT '关联任务ID，预留字段',
    name VARCHAR(255) NOT NULL COMMENT '数据集名称',
    data_type VARCHAR(32) NOT NULL COMMENT '三维数据类型，如3DTILES、OSGB',
    raw_path VARCHAR(1000) COMMENT '原始文件对象存储路径',
    raw_md5 VARCHAR(32) COMMENT '原始文件MD5',
    tileset_path VARCHAR(1000) NOT NULL COMMENT 'tileset.json本地或对象存储路径',
    tileset_url VARCHAR(1000) NOT NULL COMMENT 'tileset.json访问URL',
    center_lon DECIMAL(20,10) COMMENT '中心点经度',
    center_lat DECIMAL(20,10) COMMENT '中心点纬度',
    center_height DECIMAL(20,4) COMMENT '中心点高度',
    height_offset DECIMAL(20,4) COMMENT '高度偏移量',
    status VARCHAR(32) NOT NULL COMMENT '发布状态',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_gis_3d_dataset_md5_status (raw_md5, status),
    INDEX idx_gis_3d_dataset_status (status)
) COMMENT='三维数据集元数据表';
