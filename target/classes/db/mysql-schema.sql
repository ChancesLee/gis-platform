CREATE TABLE IF NOT EXISTS gis_import_task (
    id VARCHAR(64) PRIMARY KEY,
    data_category VARCHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(1000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    message TEXT,
    total_count INT DEFAULT 0,
    success_count INT DEFAULT 0,
    fail_count INT DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS gis_layer (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    layer_name VARCHAR(255) NOT NULL,
    layer_code VARCHAR(255) NOT NULL,
    geom_type VARCHAR(64),
    srid INT DEFAULT 4326,
    table_name VARCHAR(255) DEFAULT 'gis_feature',
    feature_count INT DEFAULT 0,
    minx DECIMAL(20,10),
    miny DECIMAL(20,10),
    maxx DECIMAL(20,10),
    maxy DECIMAL(20,10),
    style_json TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_gis_layer_task_id (task_id)
);

CREATE TABLE IF NOT EXISTS gis_3d_dataset (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64),
    name VARCHAR(255) NOT NULL,
    data_type VARCHAR(32) NOT NULL,
    raw_path VARCHAR(1000),
    tileset_path VARCHAR(1000) NOT NULL,
    tileset_url VARCHAR(1000) NOT NULL,
    center_lon DECIMAL(20,10),
    center_lat DECIMAL(20,10),
    center_height DECIMAL(20,4),
    height_offset DECIMAL(20,4),
    status VARCHAR(32) NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_gis_3d_dataset_status (status)
);
