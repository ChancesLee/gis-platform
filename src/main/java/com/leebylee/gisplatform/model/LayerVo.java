package com.leebylee.gisplatform.model;

/**
 * 图层视图对象。
 *
 * @param id 图层ID
 * @param taskId 导入任务ID
 * @param name 图层名称
 * @param geomType 几何类型
 * @param srid 空间参考ID
 * @param featureCount 要素数量
 */
public record LayerVo(String id, String taskId, String name, String geomType, Integer srid, Integer featureCount) {
}
