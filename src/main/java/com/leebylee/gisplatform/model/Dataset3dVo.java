package com.leebylee.gisplatform.model;

/**
 * 三维数据集视图对象。
 *
 * @param id 数据集ID
 * @param name 数据集名称
 * @param dataType 数据类型
 * @param tilesetUrl tileset.json访问地址
 * @param status 数据集状态
 */
public record Dataset3dVo(String id, String name, String dataType, String tilesetUrl, String status) {
}
