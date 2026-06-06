package com.leebylee.gisplatform.mapper;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.leebylee.gisplatform.model.Dataset3dVo;
import com.leebylee.gisplatform.model.LayerVo;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * MySQL元数据Mapper。
 */
@DS("master")
public interface MetadataMapper {

    /**
     * 创建导入任务。
     *
     * @param id 任务ID
     * @param category 数据类别
     * @param fileName 文件名
     * @param filePath 文件路径
     * @param fileMd5 文件MD5
     */
    void insertTask(@Param("id") String id,
                    @Param("category") String category,
                    @Param("fileName") String fileName,
                    @Param("filePath") String filePath,
                    @Param("fileMd5") String fileMd5);

    /**
     * 按文件MD5查询成功导入任务ID。
     *
     * @param category 数据类别
     * @param fileMd5 文件MD5
     * @return 任务ID
     */
    String selectSuccessfulTaskIdByMd5(@Param("category") String category,
                                       @Param("fileMd5") String fileMd5);

    /**
     * 更新任务状态。
     *
     * @param id 任务ID
     * @param status 任务状态
     * @param message 任务消息
     * @param updateTime 更新时间
     */
    void updateTask(@Param("id") String id,
                    @Param("status") String status,
                    @Param("message") String message,
                    @Param("updateTime") LocalDateTime updateTime);

    /**
     * 创建图层元数据。
     *
     * @param id 图层ID
     * @param taskId 任务ID
     * @param layerName 图层名称
     */
    void insertLayer(@Param("id") String id,
                     @Param("taskId") String taskId,
                     @Param("layerName") String layerName);

    /**
     * 更新图层要素数量。
     *
     * @param id 图层ID
     * @param featureCount 要素数量
     */
    void updateLayerFeatureCount(@Param("id") String id,
                                 @Param("featureCount") int featureCount);

    /**
     * 按任务ID查询图层ID。
     *
     * @param taskId 任务ID
     * @return 图层ID列表
     */
    List<String> selectLayerIdsByTaskId(@Param("taskId") String taskId);

    /**
     * 按任务ID删除图层元数据。
     *
     * @param taskId 任务ID
     */
    void deleteLayersByTaskId(@Param("taskId") String taskId);

    /**
     * 查询图层列表。
     *
     * @return 图层列表
     */
    List<LayerVo> selectLayers();

    /**
     * 创建三维数据集。
     *
     * @param id 数据集ID
     * @param name 数据集名称
     * @param dataType 数据类型
     * @param rawPath 原始对象路径
     * @param rawMd5 原始文件MD5
     * @param tilesetPath tileset对象路径
     * @param tilesetUrl tileset访问地址
     * @param status 发布状态
     */
    void insertDataset3d(@Param("id") String id,
                         @Param("name") String name,
                         @Param("dataType") String dataType,
                         @Param("rawPath") String rawPath,
                         @Param("rawMd5") String rawMd5,
                         @Param("tilesetPath") String tilesetPath,
                         @Param("tilesetUrl") String tilesetUrl,
                         @Param("status") String status);

    /**
     * 按原始文件MD5查询已发布三维数据集ID。
     *
     * @param rawMd5 原始文件MD5
     * @return 三维数据集ID
     */
    String selectPublishedDatasetIdByMd5(@Param("rawMd5") String rawMd5);

    /**
     * 查询三维数据集列表。
     *
     * @return 三维数据集列表
     */
    List<Dataset3dVo> selectDataset3d();
}
