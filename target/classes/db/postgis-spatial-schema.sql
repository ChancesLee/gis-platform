CREATE EXTENSION IF NOT EXISTS postgis;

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
