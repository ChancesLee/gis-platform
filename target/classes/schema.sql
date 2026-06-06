CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE IF NOT EXISTS gis_import_task (
    id VARCHAR(64) PRIMARY KEY,
    data_category VARCHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(1000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    message TEXT,
    total_count INTEGER DEFAULT 0,
    success_count INTEGER DEFAULT 0,
    fail_count INTEGER DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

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

CREATE TABLE IF NOT EXISTS gis_feature (
    id VARCHAR(64) PRIMARY KEY,
    layer_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(255),
    properties JSONB,
    geom geometry(Geometry, 4326),
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_gis_feature_layer_id ON gis_feature(layer_id);
CREATE INDEX IF NOT EXISTS idx_gis_feature_geom ON gis_feature USING GIST(geom);

CREATE TABLE IF NOT EXISTS gis_3d_dataset (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64),
    name VARCHAR(255) NOT NULL,
    data_type VARCHAR(32) NOT NULL,
    raw_path VARCHAR(1000),
    tileset_path VARCHAR(1000) NOT NULL,
    tileset_url VARCHAR(1000) NOT NULL,
    center_lon NUMERIC(20,10),
    center_lat NUMERIC(20,10),
    center_height NUMERIC(20,4),
    height_offset NUMERIC(20,4),
    status VARCHAR(32) NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
