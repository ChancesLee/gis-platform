CREATE EXTENSION IF NOT EXISTS postgis;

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
COMMENT ON COLUMN gis_feature.layer_id IS '图层ID，对应MySQL gis_layer.id';
COMMENT ON COLUMN gis_feature.source_id IS '源数据要素ID';
COMMENT ON COLUMN gis_feature.properties IS '要素属性JSON';
COMMENT ON COLUMN gis_feature.geom IS '空间几何，SRID 4326';
COMMENT ON COLUMN gis_feature.create_time IS '创建时间';

CREATE INDEX IF NOT EXISTS idx_gis_feature_layer_id ON gis_feature(layer_id);
CREATE INDEX IF NOT EXISTS idx_gis_feature_geom ON gis_feature USING GIST(geom);

COMMENT ON INDEX idx_gis_feature_layer_id IS '图层ID普通索引';
COMMENT ON INDEX idx_gis_feature_geom IS '空间几何GIST索引';
