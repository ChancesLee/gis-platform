package com.leebylee.gisplatform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * GIS数据处理配置。
 *
 * @param dataRoot 兼容旧配置的临时工作根目录
 * @param workRoot 应用临时工作根目录
 * @param workerDataRoot 兼容旧配置的转换容器内临时工作根目录
 * @param workerWorkRoot 转换容器内临时工作根目录
 * @param gdalContainerName GDAL容器名称
 * @param osgbConverterContainerName OSGB转换容器名称
 * @param commandTimeoutSeconds 外部命令超时时间，单位秒
 * @param dockerApiVersion Docker客户端访问宿主机Docker守护进程的API版本
 * @param minioEndpoint MinIO访问地址
 * @param minioAccessKey MinIO访问账号
 * @param minioSecretKey MinIO访问密码
 * @param minioBucket MinIO存储桶
 * @param minioAutoCreateBucket 是否自动创建MinIO存储桶
 * @param objectProxyUrlPrefix 对象代理访问前缀
 */
@ConfigurationProperties(prefix = "gis")
public record GisProperties(
        Path dataRoot,
        Path workRoot,
        String workerDataRoot,
        String workerWorkRoot,
        String gdalContainerName,
        String osgbConverterContainerName,
        long commandTimeoutSeconds,
        String dockerApiVersion,
        String minioEndpoint,
        String minioAccessKey,
        String minioSecretKey,
        String minioBucket,
        boolean minioAutoCreateBucket,
        String objectProxyUrlPrefix
) {
    /**
     * 获取应用临时工作根目录。
     *
     * @return 应用临时工作根目录
     */
    public Path workRoot() {
        return workRoot == null ? dataRoot : workRoot;
    }

    /**
     * 获取转换容器内临时工作根目录。
     *
     * @return 转换容器内临时工作根目录
     */
    public String workerWorkRoot() {
        return workerWorkRoot == null ? workerDataRoot : workerWorkRoot;
    }
}
