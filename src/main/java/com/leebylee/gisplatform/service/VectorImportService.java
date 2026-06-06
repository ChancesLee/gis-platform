package com.leebylee.gisplatform.service;

import com.leebylee.gisplatform.config.GisProperties;
import com.leebylee.gisplatform.model.ImportTaskVo;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 二维矢量导入服务。
 */
@Service
public class VectorImportService {

    private static final int MAX_BATCH_FILES = 20;
    private static final long MAX_BATCH_BYTES = 4L * 1024 * 1024 * 1024;

    private final GisProperties gisProperties;
    private final GdalCommandService gdalCommandService;
    private final ObjectStorageService objectStorageService;
    private final PostgisSpatialRepository postgisSpatialRepository;

    /**
     * 创建二维矢量导入服务。
     *
     * @param gisProperties GIS配置
     * @param gdalCommandService GDAL命令服务
     * @param objectStorageService 对象存储服务
     * @param postgisSpatialRepository PostGIS空间数据仓储
     */
    public VectorImportService(GisProperties gisProperties,
                               GdalCommandService gdalCommandService,
                               ObjectStorageService objectStorageService,
                               PostgisSpatialRepository postgisSpatialRepository) {
        this.gisProperties = gisProperties;
        this.gdalCommandService = gdalCommandService;
        this.objectStorageService = objectStorageService;
        this.postgisSpatialRepository = postgisSpatialRepository;
    }

    /**
     * 上传并同步导入MDB。
     *
     * @param file MDB文件
     * @return 导入任务
     */
    public ImportTaskVo importMdb(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        validateSingleFile(file);
        if (isZip(originalFilename)) {
            List<ImportTaskVo> tasks = importMdbZip(file);
            if (tasks.isEmpty()) {
                return new ImportTaskVo("", "FAILED", "压缩包内未找到.mdb文件");
            }
            if (tasks.size() > 1) {
                if (hasFailedTask(tasks)) {
                    return new ImportTaskVo("", "FAILED", "压缩包内存在重复导入或失败MDB，请使用批量接口获取完整结果");
                }
                return new ImportTaskVo("", "SUCCESS", "压缩包内MDB数量: " + tasks.size() + "，请使用批量接口获取完整结果");
            }
            return tasks.get(0);
        }
        String taskId = UUID.randomUUID().toString();
        Path taskDir = gisProperties.workRoot().resolve("raw/vector").resolve(taskId);
        Path sourcePath = taskDir.resolve("source.mdb");
        try {
            Files.createDirectories(taskDir);
            file.transferTo(sourcePath);
            return importMdbPath(sourcePath, originalFilename, taskId);
        } catch (IOException | RuntimeException e) {
            postgisSpatialRepository.updateTask(taskId, "FAILED", e.getMessage());
            return new ImportTaskVo(taskId, "FAILED", e.getMessage());
        }
    }

    /**
     * 导入已完成上传的二维文件。
     *
     * @param inputPath 已上传文件路径
     * @param originalFilename 原始文件名
     * @return 导入任务
     */
    public ImportTaskVo importUploadedFile(Path inputPath, String originalFilename) {
        if (isZip(originalFilename)) {
            List<ImportTaskVo> tasks = importMdbZip(inputPath, originalFilename);
            if (tasks.isEmpty()) {
                return new ImportTaskVo("", "FAILED", "压缩包内未找到.mdb文件");
            }
            if (tasks.size() > 1) {
                if (hasFailedTask(tasks)) {
                    return new ImportTaskVo("", "FAILED", "压缩包内存在重复导入或失败MDB，请使用批量接口获取完整结果");
                }
                return new ImportTaskVo("", "SUCCESS", "压缩包内MDB数量: " + tasks.size() + "，请使用批量接口获取完整结果");
            }
            return tasks.get(0);
        }
        return importMdbPath(inputPath, originalFilename, UUID.randomUUID().toString());
    }

    /**
     * 批量上传并同步导入MDB或包含MDB的zip。
     *
     * @param files MDB文件或包含MDB的zip文件列表
     * @return 导入任务列表
     */
    public List<ImportTaskVo> importBatch(List<MultipartFile> files) {
        validateBatchFiles(files);
        List<ImportTaskVo> tasks = new ArrayList<>();
        for (MultipartFile file : files) {
            String originalFilename = file.getOriginalFilename();
            if (isZip(originalFilename)) {
                tasks.addAll(importMdbZip(file));
            } else {
                tasks.add(importMdb(file));
            }
        }
        return tasks;
    }

    private ImportTaskVo importMdbPath(Path inputPath, String originalFilename, String taskId) {
        Path taskDir = gisProperties.workRoot().resolve("raw/vector").resolve(taskId);
        Path processedDir = gisProperties.workRoot().resolve("processed/vector").resolve(taskId);
        Path sourcePath = taskDir.resolve("source.mdb");
        String sourceObjectKey = "raw/vector/" + taskId + "/source.mdb";
        try {
            Files.createDirectories(taskDir);
            Files.createDirectories(processedDir);
            if (!inputPath.toAbsolutePath().normalize().equals(sourcePath.toAbsolutePath().normalize())) {
                Files.copy(inputPath, sourcePath, StandardCopyOption.REPLACE_EXISTING);
            }
            String fileMd5 = FileMd5Utils.md5(sourcePath);
            String duplicateTaskId = postgisSpatialRepository.findSuccessfulTaskIdByMd5("VECTOR", fileMd5);
            if (duplicateTaskId != null) {
                return new ImportTaskVo("", "FAILED", "不可重复导入");
            }
            objectStorageService.uploadFile(sourceObjectKey, sourcePath);
            postgisSpatialRepository.createTask(taskId, "VECTOR", originalFilename, sourceObjectKey, fileMd5);
            postgisSpatialRepository.updateTask(taskId, "PARSING", "开始识别图层");

            List<String> layers = gdalCommandService.listLayers(sourcePath);
            for (String layerName : layers) {
                String layerId = UUID.randomUUID().toString();
                postgisSpatialRepository.createLayer(layerId, taskId, layerName);
                String outputName = safeFileName(layerName) + ".geojsonl";
                Path output = processedDir.resolve(outputName);
                gdalCommandService.convertLayerToGeoJsonSeq(sourcePath, layerName, output);
                objectStorageService.uploadFile("processed/vector/" + taskId + "/" + outputName, output);
                postgisSpatialRepository.importGeoJsonSeq(layerId, output);
            }
            postgisSpatialRepository.updateTask(taskId, "SUCCESS", "导入成功，图层数: " + layers.size());
            return new ImportTaskVo(taskId, "SUCCESS", "导入成功");
        } catch (IOException | RuntimeException e) {
            postgisSpatialRepository.cleanupVectorTaskData(taskId);
            postgisSpatialRepository.updateTask(taskId, "FAILED", e.getMessage());
            return new ImportTaskVo(taskId, "FAILED", e.getMessage());
        }
    }

    private List<ImportTaskVo> importMdbZip(MultipartFile file) {
        try {
            return importMdbZip(file.getInputStream(), file.getOriginalFilename());
        } catch (IOException e) {
            List<ImportTaskVo> tasks = new ArrayList<>();
            tasks.add(new ImportTaskVo("", "FAILED", e.getMessage()));
            return tasks;
        }
    }

    private List<ImportTaskVo> importMdbZip(Path filePath, String originalFilename) {
        try {
            return importMdbZip(Files.newInputStream(filePath), originalFilename);
        } catch (IOException e) {
            List<ImportTaskVo> tasks = new ArrayList<>();
            tasks.add(new ImportTaskVo("", "FAILED", e.getMessage()));
            return tasks;
        }
    }

    private List<ImportTaskVo> importMdbZip(java.io.InputStream inputStream, String originalFilename) {
        String archiveId = UUID.randomUUID().toString();
        Path extractDir = gisProperties.workRoot().resolve("raw/vector-archives").resolve(archiveId);
        List<ImportTaskVo> tasks = new ArrayList<>();
        try {
            Files.createDirectories(extractDir);
            try (ZipInputStream zipInputStream = new ZipInputStream(inputStream)) {
                ZipEntry entry;
                while ((entry = zipInputStream.getNextEntry()) != null) {
                    Path target = extractDir.resolve(entry.getName()).normalize();
                    if (!target.startsWith(extractDir)) {
                        throw new IllegalStateException("非法压缩包路径: " + entry.getName());
                    }
                    if (entry.isDirectory()) {
                        Files.createDirectories(target);
                    } else {
                        Files.createDirectories(target.getParent());
                        Files.copy(zipInputStream, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            try (var stream = Files.walk(extractDir)) {
                List<Path> mdbFiles = stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".mdb"))
                        .toList();
                for (Path mdbFile : mdbFiles) {
                    tasks.add(importMdbPath(mdbFile, mdbFile.getFileName().toString(), UUID.randomUUID().toString()));
                }
            }
            if (tasks.isEmpty()) {
                tasks.add(new ImportTaskVo("", "FAILED", "压缩包内未找到.mdb文件: " + originalFilename));
            }
            return tasks;
        } catch (IOException | RuntimeException e) {
            tasks.add(new ImportTaskVo("", "FAILED", e.getMessage()));
            return tasks;
        }
    }

    private boolean isZip(String filename) {
        return filename != null && filename.toLowerCase().endsWith(".zip");
    }

    private void validateSingleFile(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.toLowerCase().endsWith(".mdb") && !filename.toLowerCase().endsWith(".zip"))) {
            throw new IllegalStateException("二维仅支持 .mdb 或 .zip");
        }
        if (file.getSize() > ResumableUploadService.VECTOR_MAX_BYTES) {
            throw new IllegalStateException("二维单次上传最大支持2GB，请分批次上传");
        }
    }

    private void validateBatchFiles(List<MultipartFile> files) {
        if (files.size() > MAX_BATCH_FILES) {
            throw new IllegalStateException("二维批量一次最多支持20个文件，请分批次上传");
        }
        long totalSize = files.stream().mapToLong(MultipartFile::getSize).sum();
        if (totalSize > MAX_BATCH_BYTES) {
            throw new IllegalStateException("二维批量一次最多支持4GB，请分批次上传");
        }
        files.forEach(this::validateSingleFile);
    }

    private String safeFileName(String input) {
        return input.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    /**
     * 判断任务列表是否存在失败任务。
     *
     * @param tasks 导入任务列表
     * @return 是否存在失败任务
     */
    private boolean hasFailedTask(List<ImportTaskVo> tasks) {
        return tasks.stream().anyMatch(task -> String.valueOf(task.status()).startsWith("FAILED"));
    }
}
