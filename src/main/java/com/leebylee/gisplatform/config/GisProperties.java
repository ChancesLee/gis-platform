package com.leebylee.gisplatform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * GIS数据处理配置。
 *
 * @param dataRoot 宿主机或应用容器内的数据根目录
 * @param workerDataRoot GDAL容器内的数据根目录
 * @param gdalContainerName GDAL容器名称
 * @param osgbConverterContainerName OSGB转换容器名称
 * @param public3dtilesUrlPrefix 三维瓦片对外访问前缀
 * @param commandTimeoutSeconds 外部命令超时时间，单位秒
 * @param minioEndpoint MinIO访问地址
 * @param minioAccessKey MinIO访问账号
 * @param minioSecretKey MinIO访问密码
 * @param minioBucket MinIO存储桶
 * @param objectProxyUrlPrefix 对象代理访问前缀
 */
@ConfigurationProperties(prefix = "gis")
public record GisProperties(
        Path dataRoot,
        String workerDataRoot,
        String gdalContainerName,
        String osgbConverterContainerName,
        String public3dtilesUrlPrefix,
        long commandTimeoutSeconds,
        String minioEndpoint,
        String minioAccessKey,
        String minioSecretKey,
        String minioBucket,
        String objectProxyUrlPrefix
) {
}
