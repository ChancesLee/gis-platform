package com.leebylee.gisplatform.model;

/**
 * 空间要素批量写入行。
 *
 * @param id 要素ID
 * @param layerId 图层ID
 * @param sourceId 源数据ID
 * @param properties 属性JSON
 * @param geometry GeoJSON几何
 */
public record SpatialFeatureInsert(
        String id,
        String layerId,
        String sourceId,
        String properties,
        String geometry
) {
}
