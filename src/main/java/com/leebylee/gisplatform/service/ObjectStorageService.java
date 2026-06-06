package com.leebylee.gisplatform.service;

import com.leebylee.gisplatform.config.GisProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 对象存储服务。
 */
@Service
public class ObjectStorageService {

    private static final Logger log = LoggerFactory.getLogger(ObjectStorageService.class);

    private final GisProperties gisProperties;
    private final MinioClient minioClient;

    /**
     * 创建对象存储服务。
     *
     * @param gisProperties GIS配置
     */
    public ObjectStorageService(GisProperties gisProperties) {
        this.gisProperties = gisProperties;
        this.minioClient = MinioClient.builder()
                .endpoint(gisProperties.minioEndpoint())
                .credentials(gisProperties.minioAccessKey(), gisProperties.minioSecretKey())
                .build();
    }

    /**
     * 初始化存储桶。
     */
    @PostConstruct
    public void initBucket() {
        try {
            log.info("开始初始化MinIO存储桶: endpoint={}, bucket={}",
                    gisProperties.minioEndpoint(), gisProperties.minioBucket());
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder()
                    .bucket(gisProperties.minioBucket())
                    .build());
            if (!exists) {
                if (!gisProperties.minioAutoCreateBucket()) {
                    log.error("MinIO存储桶不存在且未开启自动创建: bucket={}", gisProperties.minioBucket());
                    throw new IllegalStateException("MinIO存储桶不存在: " + gisProperties.minioBucket());
                }
                minioClient.makeBucket(MakeBucketArgs.builder()
                        .bucket(gisProperties.minioBucket())
                        .build());
                log.info("MinIO存储桶已创建: bucket={}", gisProperties.minioBucket());
            }
            log.info("MinIO存储桶初始化完成: bucket={}", gisProperties.minioBucket());
        } catch (Exception e) {
            log.error("初始化MinIO存储桶失败: bucket={}", gisProperties.minioBucket(), e);
            throw new IllegalStateException("初始化MinIO存储桶失败: " + e.getMessage(), e);
        }
    }

    /**
     * 上传本地文件。
     *
     * @param objectKey 对象Key
     * @param filePath 本地文件路径
     */
    public void uploadFile(String objectKey, Path filePath) {
        String normalizedObjectKey = normalizeObjectKey(objectKey);
        try (InputStream inputStream = Files.newInputStream(filePath)) {
            long size = Files.size(filePath);
            log.debug("开始上传对象: bucket={}, objectKey={}, filePath={}, size={}",
                    gisProperties.minioBucket(), normalizedObjectKey, filePath, size);
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(gisProperties.minioBucket())
                    .object(normalizedObjectKey)
                    .stream(inputStream, size, -1)
                    .contentType(contentType(filePath))
                    .build());
            log.info("对象上传完成: bucket={}, objectKey={}, size={}",
                    gisProperties.minioBucket(), normalizedObjectKey, size);
        } catch (Exception e) {
            log.error("上传对象失败: objectKey={}, filePath={}", objectKey, filePath, e);
            throw new IllegalStateException("上传对象失败: " + objectKey, e);
        }
    }

    /**
     * 上传目录下所有文件。
     *
     * @param objectPrefix 对象前缀
     * @param directory 本地目录
     */
    public void uploadDirectory(String objectPrefix, Path directory) {
        String normalizedPrefix = normalizeObjectKey(objectPrefix);
        int count = 0;
        try (var stream = Files.walk(directory)) {
            var iterator = stream.filter(Files::isRegularFile).iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                String relative = directory.relativize(path).toString().replace('\\', '/');
                uploadFile(normalizedPrefix + "/" + relative, path);
                count++;
            }
            log.info("目录上传完成: objectPrefix={}, directory={}, fileCount={}", normalizedPrefix, directory, count);
        } catch (IOException | RuntimeException e) {
            log.error("上传目录失败: objectPrefix={}, directory={}, uploadedCount={}", normalizedPrefix, directory, count, e);
            throw new IllegalStateException("上传目录失败: " + directory, e);
        }
    }

    /**
     * 读取对象。
     *
     * @param objectKey 对象Key
     * @return 对象输入流
     */
    public InputStream getObject(String objectKey) {
        String normalizedObjectKey = normalizeObjectKey(objectKey);
        try {
            log.debug("读取对象: bucket={}, objectKey={}", gisProperties.minioBucket(), normalizedObjectKey);
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(gisProperties.minioBucket())
                    .object(normalizedObjectKey)
                    .build());
        } catch (Exception e) {
            log.error("读取对象失败: objectKey={}", objectKey, e);
            throw new IllegalStateException("读取对象失败: " + objectKey, e);
        }
    }

    /**
     * 下载对象到本地临时文件。
     *
     * @param objectKey 对象Key
     * @param filePath 本地文件路径
     */
    public void downloadFile(String objectKey, Path filePath) {
        try {
            log.info("开始下载对象: objectKey={}, filePath={}", objectKey, filePath);
            Files.createDirectories(filePath.getParent());
            try (InputStream inputStream = getObject(objectKey)) {
                Files.copy(inputStream, filePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("对象下载完成: objectKey={}, filePath={}", objectKey, filePath);
        } catch (IOException e) {
            log.error("下载对象失败: objectKey={}, filePath={}", objectKey, filePath, e);
            throw new IllegalStateException("下载对象失败: " + objectKey, e);
        }
    }

    /**
     * 查询对象元数据。
     *
     * @param objectKey 对象Key
     * @return 对象元数据
     */
    public StatObjectResponse statObject(String objectKey) {
        try {
            return minioClient.statObject(StatObjectArgs.builder()
                    .bucket(gisProperties.minioBucket())
                    .object(normalizeObjectKey(objectKey))
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("查询对象失败: " + objectKey, e);
        }
    }

    /**
     * 创建对象代理URL。
     *
     * @param objectKey 对象Key
     * @return 对象代理URL
     */
    public String proxyUrl(String objectKey) {
        return gisProperties.objectProxyUrlPrefix().replaceAll("/$", "") + "/" + normalizeObjectKey(objectKey);
    }

    /**
     * 规范化对象Key。
     *
     * @param objectKey 对象Key
     * @return 规范化对象Key
     */
    public String normalizeObjectKey(String objectKey) {
        return objectKey.replace('\\', '/').replaceAll("^/+", "");
    }

    private String contentType(Path filePath) throws IOException {
        String fileName = filePath.getFileName().toString().toLowerCase();
        if (fileName.endsWith(".json")) {
            return "application/json";
        }
        if (fileName.endsWith(".gltf")) {
            return "model/gltf+json";
        }
        if (fileName.endsWith(".glb")) {
            return "model/gltf-binary";
        }
        if (fileName.endsWith(".b3dm")) {
            return "application/octet-stream";
        }
        if (fileName.endsWith(".i3dm") || fileName.endsWith(".pnts") || fileName.endsWith(".cmpt")) {
            return "application/octet-stream";
        }
        String detected = Files.probeContentType(filePath);
        if (detected != null) {
            return detected;
        }
        return "application/octet-stream";
    }
}
