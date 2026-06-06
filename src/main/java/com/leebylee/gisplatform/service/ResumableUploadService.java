package com.leebylee.gisplatform.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leebylee.gisplatform.config.GisProperties;
import com.leebylee.gisplatform.model.UploadInitRequest;
import com.leebylee.gisplatform.model.UploadSessionVo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 断点续传服务。
 */
@Service
public class ResumableUploadService {

    private static final Logger log = LoggerFactory.getLogger(ResumableUploadService.class);

    /**
     * 二维单次上传最大字节数，2GB。
     */
    public static final long VECTOR_MAX_BYTES = 2L * 1024 * 1024 * 1024;

    /**
     * 三维单次上传最大字节数，8GB。
     */
    public static final long DATASET_MAX_BYTES = 8L * 1024 * 1024 * 1024;

    private static final long CHUNK_SIZE = 8L * 1024 * 1024;
    private static final String STATUS_UPLOADING = "UPLOADING";
    private static final String STATUS_COMPLETED = "COMPLETED";

    /**
     * GIS配置。
     */
    private final GisProperties gisProperties;

    /**
     * 二维导入服务。
     */
    private final VectorImportService vectorImportService;

    /**
     * 三维数据集服务。
     */
    private final Dataset3dService dataset3dService;

    /**
     * JSON解析器。
     */
    private final ObjectMapper objectMapper;

    /**
     * 上传会话完成锁。
     */
    private final ConcurrentMap<String, SessionLock> sessionLocks = new ConcurrentHashMap<>();

    /**
     * 创建断点续传服务。
     *
     * @param gisProperties GIS配置
     * @param vectorImportService 二维导入服务
     * @param dataset3dService 三维数据集服务
     * @param objectMapper JSON解析器
     */
    public ResumableUploadService(GisProperties gisProperties,
                                  VectorImportService vectorImportService,
                                  Dataset3dService dataset3dService,
                                  ObjectMapper objectMapper) {
        this.gisProperties = gisProperties;
        this.vectorImportService = vectorImportService;
        this.dataset3dService = dataset3dService;
        this.objectMapper = objectMapper;
    }

    /**
     * 初始化上传会话。
     *
     * @param request 初始化请求
     * @return 上传会话
     */
    public UploadSessionVo init(UploadInitRequest request) {
        validateUpload(request.scope(), request.fileName(), request.totalSize());
        String sessionId = UUID.randomUUID().toString();
        Properties properties = new Properties();
        properties.setProperty("sessionId", sessionId);
        properties.setProperty("scope", request.scope());
        properties.setProperty("fileName", request.fileName());
        properties.setProperty("totalSize", String.valueOf(request.totalSize()));
        properties.setProperty("lastModified", String.valueOf(request.lastModified()));
        properties.setProperty("chunkSize", String.valueOf(CHUNK_SIZE));
        properties.setProperty("totalChunks", String.valueOf(totalChunks(request.totalSize())));
        properties.setProperty("status", STATUS_UPLOADING);
        saveProperties(sessionDir(sessionId), properties);
        log.info("断点续传会话已初始化: sessionId={}, scope={}, fileName={}, totalSize={}, totalChunks={}",
                sessionId, request.scope(), request.fileName(), request.totalSize(), totalChunks(request.totalSize()));
        return status(sessionId);
    }

    /**
     * 查询上传会话状态。
     *
     * @param sessionId 上传会话ID
     * @return 上传会话
     */
    public UploadSessionVo status(String sessionId) {
        Properties properties = loadProperties(sessionId);
        return toVo(properties, uploadedChunks(sessionId));
    }

    /**
     * 保存上传分片。
     *
     * @param sessionId 上传会话ID
     * @param chunkIndex 分片索引
     * @param chunk 分片文件
     * @return 上传会话
     */
    public UploadSessionVo uploadChunk(String sessionId, int chunkIndex, MultipartFile chunk) {
        Properties properties = loadProperties(sessionId);
        int totalChunks = Integer.parseInt(properties.getProperty("totalChunks"));
        if (chunkIndex < 0 || chunkIndex >= totalChunks) {
            throw new IllegalStateException("非法分片序号: " + chunkIndex);
        }
        Path chunkDir = sessionDir(sessionId).resolve("chunks");
        try {
            Files.createDirectories(chunkDir);
            try (InputStream inputStream = chunk.getInputStream()) {
                Files.copy(inputStream, chunkDir.resolve(chunkIndex + ".part"), StandardCopyOption.REPLACE_EXISTING);
            }
            log.debug("断点续传分片已保存: sessionId={}, chunkIndex={}, chunkSize={}",
                    sessionId, chunkIndex, chunk.getSize());
            return status(sessionId);
        } catch (IOException e) {
            log.error("保存上传分片失败: sessionId={}, chunkIndex={}", sessionId, chunkIndex, e);
            throw new IllegalStateException("保存上传分片失败: " + chunkIndex, e);
        }
    }

    /**
     * 合并上传分片并执行业务处理。
     *
     * @param sessionId 上传会话ID
     * @return 业务处理结果
     */
    public Object complete(String sessionId) {
        SessionLock lock = acquireSessionLock(sessionId);
        synchronized (lock) {
            try {
                log.info("开始完成断点续传会话: sessionId={}", sessionId);
                Properties properties = loadProperties(sessionId);
                if (STATUS_COMPLETED.equals(properties.getProperty("status"))) {
                    log.info("断点续传会话已完成，直接返回缓存结果: sessionId={}", sessionId);
                    return readResult(properties);
                }
                List<Integer> uploadedChunks = uploadedChunks(sessionId);
                int totalChunks = Integer.parseInt(properties.getProperty("totalChunks"));
                if (uploadedChunks.size() != totalChunks) {
                    log.warn("断点续传分片未完成: sessionId={}, uploadedChunks={}, totalChunks={}",
                            sessionId, uploadedChunks.size(), totalChunks);
                    throw new IllegalStateException("分片未上传完成: " + uploadedChunks.size() + "/" + totalChunks);
                }
                Path completedFile = assembleFile(sessionId, properties, uploadedChunks);
                log.info("断点续传分片合并完成: sessionId={}, completedFile={}", sessionId, completedFile);
                Object result = process(properties.getProperty("scope"), completedFile, properties.getProperty("fileName"));
                properties.setProperty("status", STATUS_COMPLETED);
                properties.setProperty("result", writeResult(result));
                saveProperties(sessionDir(sessionId), properties);
                log.info("断点续传业务处理完成: sessionId={}, scope={}, fileName={}",
                        sessionId, properties.getProperty("scope"), properties.getProperty("fileName"));
                return result;
            } finally {
                releaseSessionLock(sessionId, lock);
            }
        }
    }

    /**
     * 获取上传会话锁并增加引用计数。
     *
     * @param sessionId 上传会话ID
     * @return 上传会话锁
     */
    private SessionLock acquireSessionLock(String sessionId) {
        synchronized (sessionLocks) {
            SessionLock lock = sessionLocks.computeIfAbsent(sessionId, key -> new SessionLock());
            lock.references++;
            return lock;
        }
    }

    /**
     * 释放上传会话锁并在无引用时移除。
     *
     * @param sessionId 上传会话ID
     * @param lock 上传会话锁
     */
    private void releaseSessionLock(String sessionId, SessionLock lock) {
        synchronized (sessionLocks) {
            lock.references--;
            if (lock.references == 0) {
                sessionLocks.remove(sessionId, lock);
            }
        }
    }

    private Object process(String scope, Path completedFile, String fileName) {
        log.info("开始处理断点续传文件: scope={}, fileName={}, completedFile={}", scope, fileName, completedFile);
        if ("vector".equals(scope)) {
            return vectorImportService.importUploadedFile(completedFile, fileName);
        }
        if ("dataset".equals(scope)) {
            return dataset3dService.importUploadedFile(completedFile, fileName);
        }
        throw new IllegalStateException("非法上传范围: " + scope);
    }

    private Path assembleFile(String sessionId, Properties properties, List<Integer> uploadedChunks) {
        Path completedFile = sessionDir(sessionId).resolve("completed").resolve(safeFileName(properties.getProperty("fileName")));
        try {
            log.info("开始合并断点续传分片: sessionId={}, chunkCount={}, target={}",
                    sessionId, uploadedChunks.size(), completedFile);
            Files.createDirectories(completedFile.getParent());
            try (OutputStream outputStream = Files.newOutputStream(completedFile)) {
                for (Integer chunkIndex : uploadedChunks) {
                    Files.copy(sessionDir(sessionId).resolve("chunks").resolve(chunkIndex + ".part"), outputStream);
                }
            }
            long expectedSize = Long.parseLong(properties.getProperty("totalSize"));
            if (Files.size(completedFile) != expectedSize) {
                log.error("合并文件大小不一致: sessionId={}, actualSize={}, expectedSize={}",
                        sessionId, Files.size(completedFile), expectedSize);
                throw new IllegalStateException("合并文件大小不一致");
            }
            return completedFile;
        } catch (IOException e) {
            log.error("合并上传分片失败: sessionId={}", sessionId, e);
            throw new IllegalStateException("合并上传分片失败: " + sessionId, e);
        }
    }

    private UploadSessionVo toVo(Properties properties, List<Integer> uploadedChunks) {
        return new UploadSessionVo(
                properties.getProperty("sessionId"),
                properties.getProperty("scope"),
                properties.getProperty("fileName"),
                Long.parseLong(properties.getProperty("totalSize")),
                Long.parseLong(properties.getProperty("chunkSize")),
                Integer.parseInt(properties.getProperty("totalChunks")),
                uploadedChunks,
                properties.getProperty("status"),
                readResult(properties)
        );
    }

    private List<Integer> uploadedChunks(String sessionId) {
        Path chunkDir = sessionDir(sessionId).resolve("chunks");
        if (!Files.isDirectory(chunkDir)) {
            return List.of();
        }
        try (var stream = Files.list(chunkDir)) {
            return stream.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".part"))
                    .map(name -> Integer.parseInt(name.substring(0, name.length() - 5)))
                    .sorted(Comparator.naturalOrder())
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("读取上传分片失败: " + sessionId, e);
        }
    }

    private Properties loadProperties(String sessionId) {
        Path metaPath = sessionDir(sessionId).resolve("meta.properties");
        if (!Files.isRegularFile(metaPath)) {
            throw new IllegalStateException("上传会话不存在: " + sessionId);
        }
        Properties properties = new Properties();
        try (InputStream inputStream = Files.newInputStream(metaPath)) {
            properties.load(inputStream);
            return properties;
        } catch (IOException e) {
            throw new IllegalStateException("读取上传会话失败: " + sessionId, e);
        }
    }

    private void saveProperties(Path sessionDir, Properties properties) {
        try {
            Files.createDirectories(sessionDir);
            Path temp = sessionDir.resolve("meta.properties.tmp");
            try (OutputStream outputStream = Files.newOutputStream(temp)) {
                properties.store(outputStream, "resumable upload session");
            }
            Files.move(temp, sessionDir.resolve("meta.properties"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("保存上传会话失败", e);
        }
    }

    private Object readResult(Properties properties) {
        String result = properties.getProperty("result");
        if (result == null || result.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(result, Object.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("读取上传处理结果失败", e);
        }
    }

    private String writeResult(Object result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("保存上传处理结果失败", e);
        }
    }

    private void validateUpload(String scope, String fileName, long totalSize) {
        if ("vector".equals(scope)) {
            if (!fileName.toLowerCase().endsWith(".mdb") && !fileName.toLowerCase().endsWith(".zip")) {
                throw new IllegalStateException("二维仅支持 .mdb 或 .zip");
            }
            if (totalSize > VECTOR_MAX_BYTES) {
                throw new IllegalStateException("二维单次上传最大支持2GB，请分批次上传");
            }
            return;
        }
        if ("dataset".equals(scope)) {
            if (!fileName.toLowerCase().endsWith(".zip")) {
                throw new IllegalStateException("三维仅支持 .zip");
            }
            if (totalSize > DATASET_MAX_BYTES) {
                throw new IllegalStateException("三维单次上传最大支持8GB，请分批次上传");
            }
            return;
        }
        throw new IllegalStateException("非法上传范围: " + scope);
    }

    private int totalChunks(long totalSize) {
        return (int) ((totalSize + CHUNK_SIZE - 1) / CHUNK_SIZE);
    }

    private Path sessionDir(String sessionId) {
        if (!sessionId.matches("[a-zA-Z0-9-]{36}")) {
            throw new IllegalStateException("非法上传会话ID: " + sessionId);
        }
        Path uploadRoot = gisProperties.workRoot().resolve("uploads").normalize();
        Path sessionDir = uploadRoot.resolve(sessionId).normalize();
        if (!sessionDir.startsWith(uploadRoot)) {
            throw new IllegalStateException("非法上传会话ID: " + sessionId);
        }
        return sessionDir;
    }

    private String safeFileName(String input) {
        return input.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    /**
     * 上传会话锁。
     */
    private static class SessionLock {

        /**
         * 当前引用计数。
         */
        private int references;
    }
}
