package com.leebylee.gisplatform.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leebylee.gisplatform.mapper.MetadataMapper;
import com.leebylee.gisplatform.mapper.SpatialFeatureMapper;
import com.leebylee.gisplatform.model.Dataset3dVo;
import com.leebylee.gisplatform.model.LayerVo;
import org.springframework.stereotype.Repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * GIS数据仓储。
 */
@Repository
public class PostgisSpatialRepository {

    private final MetadataMapper metadataMapper;
    private final SpatialFeatureMapper spatialFeatureMapper;
    private final ObjectMapper objectMapper;

    /**
     * 创建GIS数据仓储。
     *
     * @param metadataMapper 元数据Mapper
     * @param spatialFeatureMapper 空间要素Mapper
     * @param objectMapper JSON解析器
     */
    public PostgisSpatialRepository(MetadataMapper metadataMapper,
                                    SpatialFeatureMapper spatialFeatureMapper,
                                    ObjectMapper objectMapper) {
        this.metadataMapper = metadataMapper;
        this.spatialFeatureMapper = spatialFeatureMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 创建导入任务。
     *
     * @param id 任务ID
     * @param category 数据类别
     * @param fileName 文件名
     * @param filePath 文件路径
     */
    public void createTask(String id, String category, String fileName, String filePath) {
        metadataMapper.insertTask(id, category, fileName, filePath);
    }

    /**
     * 更新任务状态。
     *
     * @param id 任务ID
     * @param status 任务状态
     * @param message 任务消息
     */
    public void updateTask(String id, String status, String message) {
        metadataMapper.updateTask(id, status, message, LocalDateTime.now());
    }

    /**
     * 保存图层。
     *
     * @param id 图层ID
     * @param taskId 任务ID
     * @param layerName 图层名称
     */
    public void createLayer(String id, String taskId, String layerName) {
        metadataMapper.insertLayer(id, taskId, layerName);
    }

    /**
     * 导入GeoJSONSeq文件。
     *
     * @param layerId 图层ID
     * @param geoJsonSeqPath GeoJSONSeq文件路径
     * @return 导入数量
     */
    public int importGeoJsonSeq(String layerId, Path geoJsonSeqPath) {
        int count = 0;
        try (BufferedReader reader = Files.newBufferedReader(geoJsonSeqPath)) {
            String line;
            while ((line = reader.readLine()) != null) {
                JsonNode feature = objectMapper.readTree(line);
                JsonNode geometry = feature.path("geometry");
                JsonNode properties = feature.path("properties");
                String sourceId = feature.path("id").asText(null);
                spatialFeatureMapper.insertFeature(UUID.randomUUID().toString(), layerId, sourceId,
                        properties.isMissingNode() ? "{}" : properties.toString(), geometry.toString());
                count++;
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取GeoJSONSeq失败: " + geoJsonSeqPath, e);
        }
        metadataMapper.updateLayerFeatureCount(layerId, count);
        return count;
    }

    /**
     * 查询图层列表。
     *
     * @return 图层列表
     */
    public List<LayerVo> listLayers() {
        return metadataMapper.selectLayers();
    }

    /**
     * 查询图层范围内GeoJSON。
     *
     * @param layerId 图层ID
     * @param minx 最小经度
     * @param miny 最小纬度
     * @param maxx 最大经度
     * @param maxy 最大纬度
     * @return GeoJSON FeatureCollection字符串
     */
    public String queryFeatures(String layerId, double minx, double miny, double maxx, double maxy) {
        return spatialFeatureMapper.selectFeatures(layerId, minx, miny, maxx, maxy);
    }

    /**
     * 保存三维数据集。
     *
     * @param id 数据集ID
     * @param name 数据集名称
     * @param dataType 三维数据类型
     * @param rawPath 原始数据路径
     * @param tilesetPath tileset本地路径
     * @param tilesetUrl tileset访问地址
     * @param status 发布状态
     */
    public void createDataset3d(String id, String name, String dataType, String rawPath, String tilesetPath,
                                String tilesetUrl, String status) {
        metadataMapper.insertDataset3d(id, name, dataType, rawPath, tilesetPath, tilesetUrl, status);
    }

    /**
     * 查询三维数据集列表。
     *
     * @return 三维数据集列表
     */
    public List<Dataset3dVo> listDataset3d() {
        return metadataMapper.selectDataset3d();
    }
}
