package com.leebylee.gisplatform.mapper;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.leebylee.gisplatform.model.SpatialFeatureInsert;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 空间要素Mapper。
 */
@DS("spatial")
public interface SpatialFeatureMapper {

    /**
     * 写入PostGIS空间要素。
     *
     * @param id 要素ID
     * @param layerId 图层ID
     * @param sourceId 源数据ID
     * @param properties 属性JSON
     * @param geometry GeoJSON几何
     */
    void insertFeature(@Param("id") String id,
                       @Param("layerId") String layerId,
                       @Param("sourceId") String sourceId,
                       @Param("properties") String properties,
                       @Param("geometry") String geometry);

    /**
     * 批量写入PostGIS空间要素。
     *
     * @param features 空间要素行列表
     */
    void insertFeatures(@Param("features") List<SpatialFeatureInsert> features);

    /**
     * 按图层ID列表删除空间要素。
     *
     * @param layerIds 图层ID列表
     */
    void deleteFeaturesByLayerIds(@Param("layerIds") List<String> layerIds);

    /**
     * 按图层和范围查询GeoJSON。
     *
     * @param layerId 图层ID
     * @param minx 最小经度
     * @param miny 最小纬度
     * @param maxx 最大经度
     * @param maxy 最大纬度
     * @return GeoJSON FeatureCollection字符串
     */
    String selectFeatures(@Param("layerId") String layerId,
                          @Param("minx") double minx,
                          @Param("miny") double miny,
                          @Param("maxx") double maxx,
                          @Param("maxy") double maxy);
}
