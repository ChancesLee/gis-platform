package com.leebylee.gisplatform.service;

import com.leebylee.gisplatform.config.GisProperties;
import com.leebylee.gisplatform.model.Dataset3dVo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 三维数据集服务。
 */
@Service
public class Dataset3dService {

    private static final Logger log = LoggerFactory.getLogger(Dataset3dService.class);
    private static final int MAX_BATCH_FILES = 10;
    private static final long MAX_BATCH_BYTES = 16L * 1024 * 1024 * 1024;

    private final GisProperties gisProperties;
    private final OsgbCommandService osgbCommandService;
    private final ObjectStorageService objectStorageService;
    private final PostgisSpatialRepository postgisSpatialRepository;

    /**
     * 创建三维数据集服务。
     *
     * @param gisProperties GIS配置
     * @param osgbCommandService OSGB转换命令服务
     * @param objectStorageService 对象存储服务
     * @param postgisSpatialRepository PostGIS空间数据仓储
     */
    public Dataset3dService(GisProperties gisProperties,
                            OsgbCommandService osgbCommandService,
                            ObjectStorageService objectStorageService,
                            PostgisSpatialRepository postgisSpatialRepository) {
        this.gisProperties = gisProperties;
        this.osgbCommandService = osgbCommandService;
        this.objectStorageService = objectStorageService;
        this.postgisSpatialRepository = postgisSpatialRepository;
    }

    /**
     * 上传并发布3D Tiles zip。
     *
     * @param file 3D Tiles zip文件
     * @return 三维数据集
     */
    public Dataset3dVo import3dTiles(MultipartFile file) {
        validateSingleFile(file);
        String datasetId = UUID.randomUUID().toString();
        String name = file.getOriginalFilename() == null ? datasetId : file.getOriginalFilename();
        Path rawDir = gisProperties.workRoot().resolve("raw/3dtiles").resolve(datasetId);
        Path outputDir = gisProperties.workRoot().resolve("public/3dtiles").resolve(datasetId);
        Path sourcePath = rawDir.resolve("source.zip");
        String rawObjectKey = "raw/3dtiles/" + datasetId + "/source.zip";
        try {
            log.info("开始3D Tiles上传发布: datasetId={}, fileName={}, size={}", datasetId, name, file.getSize());
            Files.createDirectories(rawDir);
            Files.createDirectories(outputDir);
            file.transferTo(sourcePath);
            String rawMd5 = FileMd5Utils.md5(sourcePath);
            String duplicateDatasetId = postgisSpatialRepository.findPublishedDatasetIdByMd5(rawMd5);
            if (duplicateDatasetId != null) {
                log.warn("3D Tiles重复发布拦截: datasetId={}, duplicateDatasetId={}, md5={}",
                        datasetId, duplicateDatasetId, rawMd5);
                return new Dataset3dVo("", name, "3DTILES", "", "FAILED: 不可重复导入");
            }
            objectStorageService.uploadFile(rawObjectKey, sourcePath);
            try (InputStream inputStream = Files.newInputStream(sourcePath)) {
                unzip(inputStream, outputDir);
            }
            Path tileset = findTileset(outputDir);
            if (tileset == null) {
                throw new IllegalStateException("压缩包内未找到 tileset.json");
            }
            String relativeTileset = outputDir.relativize(tileset).toString().replace('\\', '/');
            objectStorageService.uploadDirectory("3dtiles/" + datasetId, outputDir);
            String tilesetObjectKey = "3dtiles/" + datasetId + "/" + relativeTileset;
            String url = objectStorageService.proxyUrl(tilesetObjectKey);
            postgisSpatialRepository.createDataset3d(datasetId, name, "3DTILES", rawObjectKey, rawMd5, tilesetObjectKey, url, "PUBLISHED");
            log.info("3D Tiles发布完成: datasetId={}, tilesetObjectKey={}", datasetId, tilesetObjectKey);
            return new Dataset3dVo(datasetId, name, "3DTILES", url, "PUBLISHED");
        } catch (IOException | RuntimeException e) {
            log.error("3D Tiles发布失败: datasetId={}, fileName={}", datasetId, name, e);
            throw new IllegalStateException("发布3D Tiles失败: " + e.getMessage(), e);
        }
    }

    /**
     * 自动识别并发布3D Tiles zip或OSGB zip。
     *
     * @param file 三维zip文件
     * @return 三维数据集
     */
    public Dataset3dVo importAuto(MultipartFile file) {
        validateSingleFile(file);
        ZipType zipType = detectZipType(file);
        log.info("三维ZIP类型识别完成: fileName={}, zipType={}", file.getOriginalFilename(), zipType);
        if (zipType == ZipType.TILES3D) {
            return import3dTiles(file);
        }
        if (zipType == ZipType.OSGB) {
            return importOsgbZip(file);
        }
        throw new IllegalStateException("压缩包内未找到 tileset.json 或 .osgb 文件");
    }

    /**
     * 发布已完成上传的三维zip文件。
     *
     * @param inputPath 已上传文件路径
     * @param originalFilename 原始文件名
     * @return 三维数据集
     */
    public Dataset3dVo importUploadedFile(Path inputPath, String originalFilename) {
        ZipType zipType = detectZipType(inputPath, originalFilename);
        log.info("三维断点续传文件类型识别完成: fileName={}, inputPath={}, zipType={}",
                originalFilename, inputPath, zipType);
        if (zipType == ZipType.TILES3D) {
            return import3dTilesPath(inputPath, originalFilename);
        }
        if (zipType == ZipType.OSGB) {
            return importOsgbZipPath(inputPath, originalFilename);
        }
        throw new IllegalStateException("压缩包内未找到 tileset.json 或 .osgb 文件");
    }

    /**
     * 批量自动识别并发布三维zip文件。
     *
     * @param files 三维zip文件列表
     * @return 三维数据集列表
     */
    public List<Dataset3dVo> importBatch(List<MultipartFile> files) {
        validateBatchFiles(files);
        log.info("开始三维批量导入: fileCount={}, totalSize={}", files.size(),
                files.stream().mapToLong(MultipartFile::getSize).sum());
        List<Dataset3dVo> datasets = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                datasets.add(importAuto(file));
            } catch (RuntimeException e) {
                log.error("三维批量单文件导入失败: fileName={}", file.getOriginalFilename(), e);
                datasets.add(failedDataset(file, e));
            }
        }
        return datasets;
    }

    /**
     * 上传OSGB zip并转换发布3D Tiles。
     *
     * @param file OSGB zip文件
     * @return 三维数据集
     */
    public Dataset3dVo importOsgbZip(MultipartFile file) {
        validateSingleFile(file);
        String datasetId = UUID.randomUUID().toString();
        String name = file.getOriginalFilename() == null ? datasetId : file.getOriginalFilename();
        Path rawDir = gisProperties.workRoot().resolve("raw/osgb").resolve(datasetId);
        Path sourcePath = rawDir.resolve("source.zip");
        try {
            log.info("开始OSGB ZIP上传转换: datasetId={}, fileName={}, size={}", datasetId, name, file.getSize());
            Files.createDirectories(rawDir);
            file.transferTo(sourcePath);
            String rawMd5 = FileMd5Utils.md5(sourcePath);
            String duplicateDatasetId = postgisSpatialRepository.findPublishedDatasetIdByMd5(rawMd5);
            if (duplicateDatasetId != null) {
                log.warn("OSGB ZIP重复发布拦截: datasetId={}, duplicateDatasetId={}, md5={}",
                        datasetId, duplicateDatasetId, rawMd5);
                return new Dataset3dVo("", name, "OSGB", "", "FAILED: 不可重复导入");
            }
            objectStorageService.uploadFile("raw/osgb/" + datasetId + "/source.zip", sourcePath);
            try (InputStream inputStream = Files.newInputStream(sourcePath)) {
                unzip(inputStream, rawDir);
            }
            Path osgbRoot = findOsgbRoot(rawDir);
            log.info("OSGB ZIP解压完成: datasetId={}, osgbRoot={}", datasetId, osgbRoot);
            return convertAndPublishOsgb(datasetId, name, osgbRoot, rawMd5);
        } catch (IOException | RuntimeException e) {
            log.error("OSGB ZIP转换发布失败: datasetId={}, fileName={}", datasetId, name, e);
            return failedDataset(datasetId, name, rawDir, e);
        }
    }

    private Dataset3dVo import3dTilesPath(Path inputPath, String originalFilename) {
        String datasetId = UUID.randomUUID().toString();
        String name = originalFilename == null ? datasetId : originalFilename;
        Path rawDir = gisProperties.workRoot().resolve("raw/3dtiles").resolve(datasetId);
        Path outputDir = gisProperties.workRoot().resolve("public/3dtiles").resolve(datasetId);
        Path sourcePath = rawDir.resolve("source.zip");
        String rawObjectKey = "raw/3dtiles/" + datasetId + "/source.zip";
        try {
            log.info("开始3D Tiles路径发布: datasetId={}, fileName={}, inputPath={}", datasetId, name, inputPath);
            Files.createDirectories(rawDir);
            Files.createDirectories(outputDir);
            Files.copy(inputPath, sourcePath, StandardCopyOption.REPLACE_EXISTING);
            String rawMd5 = FileMd5Utils.md5(sourcePath);
            String duplicateDatasetId = postgisSpatialRepository.findPublishedDatasetIdByMd5(rawMd5);
            if (duplicateDatasetId != null) {
                log.warn("3D Tiles路径重复发布拦截: datasetId={}, duplicateDatasetId={}, md5={}",
                        datasetId, duplicateDatasetId, rawMd5);
                return new Dataset3dVo("", name, "3DTILES", "", "FAILED: 不可重复导入");
            }
            objectStorageService.uploadFile(rawObjectKey, sourcePath);
            try (InputStream inputStream = Files.newInputStream(sourcePath)) {
                unzip(inputStream, outputDir);
            }
            Path tileset = findTileset(outputDir);
            if (tileset == null) {
                throw new IllegalStateException("压缩包内未找到 tileset.json");
            }
            String relativeTileset = outputDir.relativize(tileset).toString().replace('\\', '/');
            objectStorageService.uploadDirectory("3dtiles/" + datasetId, outputDir);
            String tilesetObjectKey = "3dtiles/" + datasetId + "/" + relativeTileset;
            String url = objectStorageService.proxyUrl(tilesetObjectKey);
            postgisSpatialRepository.createDataset3d(datasetId, name, "3DTILES", rawObjectKey, rawMd5, tilesetObjectKey, url, "PUBLISHED");
            log.info("3D Tiles路径发布完成: datasetId={}, tilesetObjectKey={}", datasetId, tilesetObjectKey);
            return new Dataset3dVo(datasetId, name, "3DTILES", url, "PUBLISHED");
        } catch (IOException | RuntimeException e) {
            log.error("3D Tiles路径发布失败: datasetId={}, fileName={}, inputPath={}", datasetId, name, inputPath, e);
            throw new IllegalStateException("发布3D Tiles失败: " + e.getMessage(), e);
        }
    }

    private Dataset3dVo importOsgbZipPath(Path inputPath, String originalFilename) {
        String datasetId = UUID.randomUUID().toString();
        String name = originalFilename == null ? datasetId : originalFilename;
        Path rawDir = gisProperties.workRoot().resolve("raw/osgb").resolve(datasetId);
        Path sourcePath = rawDir.resolve("source.zip");
        try {
            log.info("开始OSGB ZIP路径转换: datasetId={}, fileName={}, inputPath={}", datasetId, name, inputPath);
            Files.createDirectories(rawDir);
            Files.copy(inputPath, sourcePath, StandardCopyOption.REPLACE_EXISTING);
            String rawMd5 = FileMd5Utils.md5(sourcePath);
            String duplicateDatasetId = postgisSpatialRepository.findPublishedDatasetIdByMd5(rawMd5);
            if (duplicateDatasetId != null) {
                log.warn("OSGB ZIP路径重复发布拦截: datasetId={}, duplicateDatasetId={}, md5={}",
                        datasetId, duplicateDatasetId, rawMd5);
                return new Dataset3dVo("", name, "OSGB", "", "FAILED: 不可重复导入");
            }
            objectStorageService.uploadFile("raw/osgb/" + datasetId + "/source.zip", sourcePath);
            try (InputStream inputStream = Files.newInputStream(sourcePath)) {
                unzip(inputStream, rawDir);
            }
            Path osgbRoot = findOsgbRoot(rawDir);
            log.info("OSGB ZIP路径解压完成: datasetId={}, osgbRoot={}", datasetId, osgbRoot);
            return convertAndPublishOsgb(datasetId, name, osgbRoot, rawMd5);
        } catch (IOException | RuntimeException e) {
            log.error("OSGB ZIP路径转换发布失败: datasetId={}, fileName={}, inputPath={}", datasetId, name, inputPath, e);
            return failedDataset(datasetId, name, rawDir, e);
        }
    }

    /**
     * 导入OSGB本地目录并转换发布3D Tiles。
     *
     * @param sourceDir OSGB本地目录
     * @return 三维数据集
     */
    public Dataset3dVo importOsgbPath(Path sourceDir) {
        String datasetId = UUID.randomUUID().toString();
        String name = sourceDir.getFileName() == null ? datasetId : sourceDir.getFileName().toString();
        Path rawDir = gisProperties.workRoot().resolve("raw/osgb").resolve(datasetId);
        try {
            log.info("开始OSGB本机目录转换: datasetId={}, sourceDir={}", datasetId, sourceDir);
            if (!Files.isDirectory(sourceDir)) {
                throw new IllegalStateException("OSGB目录不存在: " + sourceDir);
            }
            Path osgbRoot = resolveOsgbRoot(sourceDir);
            if (osgbRoot.equals(sourceDir)) {
                osgbRoot = findOsgbRoot(sourceDir);
            }
            copyDirectory(osgbRoot, rawDir);
            objectStorageService.uploadDirectory("raw/osgb/" + datasetId, rawDir);
            log.info("OSGB本机目录复制完成: datasetId={}, osgbRoot={}, rawDir={}", datasetId, osgbRoot, rawDir);
            return convertAndPublishOsgb(datasetId, name, rawDir, null);
        } catch (IOException | RuntimeException e) {
            log.error("OSGB本机目录转换发布失败: datasetId={}, sourceDir={}", datasetId, sourceDir, e);
            return failedDataset(datasetId, name, rawDir, e);
        }
    }

    /**
     * 查询三维数据集列表。
     *
     * @return 三维数据集列表
     */
    public List<Dataset3dVo> list() {
        return postgisSpatialRepository.listDataset3d();
    }

    private void unzip(InputStream inputStream, Path outputDir) throws IOException {
        try (ZipInputStream zipInputStream = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                Path target = outputDir.resolve(entry.getName()).normalize();
                if (!target.startsWith(outputDir)) {
                    throw new IllegalStateException("非法压缩包路径: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(zipInputStream, target);
                }
            }
        }
    }

    private Path findTileset(Path root) throws IOException {
        try (var stream = Files.walk(root)) {
            return stream.filter(path -> path.getFileName().toString().equals("tileset.json"))
                    .findFirst()
                    .orElse(null);
        }
    }

    private Dataset3dVo convertAndPublishOsgb(String datasetId, String name, Path rawDir, String rawMd5) throws IOException {
        Path outputDir = gisProperties.workRoot().resolve("public/3dtiles").resolve(datasetId);
        Files.createDirectories(outputDir);
        log.info("开始OSGB容器转换: datasetId={}, rawDir={}, outputDir={}", datasetId, rawDir, outputDir);
        osgbCommandService.convertTo3dTiles(rawDir, outputDir);
        Path tileset = findTileset(outputDir);
        if (tileset == null) {
            throw new IllegalStateException("OSGB转换后未找到 tileset.json");
        }
        String relativeTileset = outputDir.relativize(tileset).toString().replace('\\', '/');
        objectStorageService.uploadDirectory("3dtiles/" + datasetId, outputDir);
        String tilesetObjectKey = "3dtiles/" + datasetId + "/" + relativeTileset;
        String url = objectStorageService.proxyUrl(tilesetObjectKey);
        postgisSpatialRepository.createDataset3d(datasetId, name, "OSGB", "raw/osgb/" + datasetId, rawMd5, tilesetObjectKey, url, "PUBLISHED");
        log.info("OSGB转换发布完成: datasetId={}, tilesetObjectKey={}", datasetId, tilesetObjectKey);
        return new Dataset3dVo(datasetId, name, "OSGB", url, "PUBLISHED");
    }

    private Dataset3dVo failedDataset(String datasetId, String name, Path rawDir, Exception exception) {
        String message = exception.getMessage();
        log.warn("记录三维失败数据集: datasetId={}, name={}, rawDir={}, message={}", datasetId, name, rawDir, message);
        postgisSpatialRepository.createDataset3d(datasetId, name, "OSGB", "raw/osgb/" + datasetId, null, "raw/osgb/" + datasetId, "", "FAILED");
        return new Dataset3dVo(datasetId, name, "OSGB", "", "FAILED: " + message);
    }

    private Dataset3dVo failedDataset(MultipartFile file, RuntimeException exception) {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        return new Dataset3dVo("", name, "UNKNOWN", "", "FAILED: " + exception.getMessage());
    }

    private void copyDirectory(Path sourceDir, Path targetDir) throws IOException {
        try (var stream = Files.walk(sourceDir)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path source = iterator.next();
                Path target = targetDir.resolve(sourceDir.relativize(source).toString()).normalize();
                if (!target.startsWith(targetDir)) {
                    throw new IllegalStateException("非法目录路径: " + source);
                }
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private Path resolveOsgbRoot(Path sourceDir) {
        Path current = sourceDir.toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("metadata.xml")) && Files.isDirectory(current.resolve("Data"))) {
                return current;
            }
            current = current.getParent();
        }
        return sourceDir;
    }

    private Path findOsgbRoot(Path root) throws IOException {
        try (var stream = Files.walk(root)) {
            return stream.filter(Files::isDirectory)
                    .filter(path -> Files.isRegularFile(path.resolve("metadata.xml")) && Files.isDirectory(path.resolve("Data")))
                    .findFirst()
                    .orElse(root);
        }
    }

    private ZipType detectZipType(MultipartFile file) {
        boolean hasOsgb = false;
        try (ZipInputStream zipInputStream = new ZipInputStream(file.getInputStream())) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/').toLowerCase();
                if (name.endsWith("/tileset.json") || name.equals("tileset.json")) {
                    return ZipType.TILES3D;
                }
                if (name.endsWith(".osgb")) {
                    hasOsgb = true;
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取三维压缩包失败: " + file.getOriginalFilename(), e);
        }
        return hasOsgb ? ZipType.OSGB : ZipType.UNKNOWN;
    }

    private void validateSingleFile(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".zip")) {
            throw new IllegalStateException("三维仅支持 .zip");
        }
        if (file.getSize() > ResumableUploadService.DATASET_MAX_BYTES) {
            throw new IllegalStateException("三维单次上传最大支持8GB，请分批次上传");
        }
    }

    private void validateBatchFiles(List<MultipartFile> files) {
        if (files.size() > MAX_BATCH_FILES) {
            throw new IllegalStateException("三维批量一次最多支持10个文件，请分批次上传");
        }
        long totalSize = files.stream().mapToLong(MultipartFile::getSize).sum();
        if (totalSize > MAX_BATCH_BYTES) {
            throw new IllegalStateException("三维批量一次最多支持16GB，请分批次上传");
        }
        files.forEach(this::validateSingleFile);
    }

    private ZipType detectZipType(Path filePath, String originalFilename) {
        boolean hasOsgb = false;
        try (ZipInputStream zipInputStream = new ZipInputStream(Files.newInputStream(filePath))) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/').toLowerCase();
                if (name.endsWith("/tileset.json") || name.equals("tileset.json")) {
                    return ZipType.TILES3D;
                }
                if (name.endsWith(".osgb")) {
                    hasOsgb = true;
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取三维压缩包失败: " + originalFilename, e);
        }
        return hasOsgb ? ZipType.OSGB : ZipType.UNKNOWN;
    }

    private enum ZipType {
        TILES3D,
        OSGB,
        UNKNOWN
    }
}
