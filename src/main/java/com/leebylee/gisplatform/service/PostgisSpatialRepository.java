package com.leebylee.gisplatform.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leebylee.gisplatform.mapper.MetadataMapper;
import com.leebylee.gisplatform.mapper.SpatialFeatureMapper;
import com.leebylee.gisplatform.model.Dataset3dVo;
import com.leebylee.gisplatform.model.LayerVo;
import com.leebylee.gisplatform.model.SpatialFeatureInsert;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * GIS数据仓储。
 */
@Repository
public class PostgisSpatialRepository {

    private static final Logger log = LoggerFactory.getLogger(PostgisSpatialRepository.class);
    private static final int FEATURE_BATCH_SIZE = 500;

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
     * @param fileMd5 文件MD5
     */
    public void createTask(String id, String category, String fileName, String filePath, String fileMd5) {
        metadataMapper.insertTask(id, category, fileName, filePath, fileMd5);
        log.info("导入任务已创建: id={}, category={}, fileName={}, filePath={}", id, category, fileName, filePath);
    }

    /**
     * 查询成功导入任务ID。
     *
     * @param category 数据类别
     * @param fileMd5 文件MD5
     * @return 任务ID
     */
    public String findSuccessfulTaskIdByMd5(String category, String fileMd5) {
        return metadataMapper.selectSuccessfulTaskIdByMd5(category, fileMd5);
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
        log.info("导入任务状态已更新: id={}, status={}, message={}", id, status, message);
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
        log.info("图层元数据已创建: layerId={}, taskId={}, layerName={}", id, taskId, layerName);
    }

    /**
     * 清理导入任务已写入的图层和空间要素。
     *
     * @param taskId 任务ID
     */
    public void cleanupVectorTaskData(String taskId) {
        List<String> layerIds = metadataMapper.selectLayerIdsByTaskId(taskId);
        if (!layerIds.isEmpty()) {
            log.warn("清理二维任务已写入数据: taskId={}, layerCount={}", taskId, layerIds.size());
            spatialFeatureMapper.deleteFeaturesByLayerIds(layerIds);
            metadataMapper.deleteLayersByTaskId(taskId);
        }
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
        List<SpatialFeatureInsert> batch = new ArrayList<>(FEATURE_BATCH_SIZE);
        log.info("开始导入GeoJSONSeq: layerId={}, path={}", layerId, geoJsonSeqPath);
        try (BufferedReader reader = Files.newBufferedReader(geoJsonSeqPath)) {
            String line;
            while ((line = reader.readLine()) != null) {
                JsonNode feature = objectMapper.readTree(line);
                JsonNode geometry = feature.path("geometry");
                if (isEmptyGeometry(geometry)) {
                    continue;
                }
                JsonNode properties = feature.path("properties");
                String sourceId = feature.path("id").asText(null);
                batch.add(new SpatialFeatureInsert(UUID.randomUUID().toString(), layerId, sourceId,
                        properties.isMissingNode() ? "{}" : properties.toString(), geometry.toString()));
                count++;
                if (batch.size() >= FEATURE_BATCH_SIZE) {
                    spatialFeatureMapper.insertFeatures(batch);
                    log.debug("GeoJSONSeq批量入库完成: layerId={}, currentCount={}", layerId, count);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                spatialFeatureMapper.insertFeatures(batch);
            }
        } catch (IOException e) {
            log.error("读取GeoJSONSeq失败: layerId={}, path={}", layerId, geoJsonSeqPath, e);
            throw new IllegalStateException("读取GeoJSONSeq失败: " + geoJsonSeqPath, e);
        }
        metadataMapper.updateLayerFeatureCount(layerId, count);
        log.info("GeoJSONSeq导入完成: layerId={}, featureCount={}", layerId, count);
        return count;
    }

    private boolean isEmptyGeometry(JsonNode geometry) {
        if (geometry.isMissingNode() || geometry.isNull()) {
            return true;
        }
        String type = geometry.path("type").asText("");
        if (type.isBlank()) {
            return true;
        }
        JsonNode coordinates = geometry.path("coordinates");
        return !"GeometryCollection".equals(type) && (coordinates.isMissingNode() || coordinates.isNull());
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
     * @param rawMd5 原始文件MD5
     * @param tilesetPath tileset本地路径
     * @param tilesetUrl tileset访问地址
     * @param status 发布状态
     */
    public void createDataset3d(String id, String name, String dataType, String rawPath, String rawMd5, String tilesetPath,
                                String tilesetUrl, String status) {
        metadataMapper.insertDataset3d(id, name, dataType, rawPath, rawMd5, tilesetPath, tilesetUrl, status);
        log.info("三维数据集元数据已创建: id={}, name={}, dataType={}, status={}, tilesetPath={}",
                id, name, dataType, status, tilesetPath);
    }

    /**
     * 查询已发布三维数据集ID。
     *
     * @param rawMd5 原始文件MD5
     * @return 三维数据集ID
     */
    public String findPublishedDatasetIdByMd5(String rawMd5) {
        return metadataMapper.selectPublishedDatasetIdByMd5(rawMd5);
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
