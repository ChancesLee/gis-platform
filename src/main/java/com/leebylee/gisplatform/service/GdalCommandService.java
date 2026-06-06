package com.leebylee.gisplatform.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leebylee.gisplatform.config.GisProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GDAL容器命令服务。
 */
@Service
public class GdalCommandService {

    private static final Logger log = LoggerFactory.getLogger(GdalCommandService.class);
    private static final Pattern DOCKER_MAX_API_VERSION_PATTERN =
            Pattern.compile("Maximum supported API version is ([0-9.]+)");

    private final GisProperties gisProperties;
    private final ObjectMapper objectMapper;

    /**
     * 创建GDAL容器命令服务。
     *
     * @param gisProperties GIS配置
     * @param objectMapper JSON解析器
     */
    public GdalCommandService(GisProperties gisProperties, ObjectMapper objectMapper) {
        this.gisProperties = gisProperties;
        this.objectMapper = objectMapper;
    }

    /**
     * 读取MDB图层列表。
     *
     * @param mdbPath MDB宿主机路径
     * @return 图层名称列表
     */
    public List<String> listLayers(Path mdbPath) {
        PgeoDataSource dataSource = createPgeoDataSource(mdbPath);
        log.info("开始GDAL识别图层: mdbPath={}, workerOdbcIniPath={}", mdbPath, dataSource.workerOdbcIniPath());
        CommandResult result = run(List.of("docker", "exec", gisProperties.gdalContainerName(),
                "env", "ODBCINI=" + dataSource.workerOdbcIniPath(),
                "ogrinfo", "-json", "PGeo:" + dataSource.dsn()));
        if (result.exitCode() != 0) {
            log.error("GDAL识别图层失败: mdbPath={}, exitCode={}, output={}", mdbPath, result.exitCode(), result.output());
            throw new IllegalStateException(result.output());
        }
        List<String> layers = parseLayerNames(result.output());
        log.info("GDAL识别图层完成: mdbPath={}, layerCount={}", mdbPath, layers.size());
        return layers;
    }

    /**
     * 转换MDB单图层到GeoJSONSeq。
     *
     * @param mdbPath MDB宿主机路径
     * @param layerName 图层名称
     * @param outputPath 输出宿主机路径
     */
    public void convertLayerToGeoJsonSeq(Path mdbPath, String layerName, Path outputPath) {
        PgeoDataSource dataSource = createPgeoDataSource(mdbPath);
        String input = "PGeo:" + dataSource.dsn();
        String output = toWorkerPath(outputPath);
        log.info("开始GDAL转换图层: mdbPath={}, layerName={}, outputPath={}, workerOutput={}",
                mdbPath, layerName, outputPath, output);
        CommandResult result = run(List.of("docker", "exec", gisProperties.gdalContainerName(),
                "env", "ODBCINI=" + dataSource.workerOdbcIniPath(),
                "ogr2ogr", "-f", "GeoJSONSeq", output, input, layerName, "-t_srs", "EPSG:4326"));
        if (result.exitCode() != 0) {
            log.error("GDAL转换图层失败: mdbPath={}, layerName={}, exitCode={}, output={}",
                    mdbPath, layerName, result.exitCode(), result.output());
            throw new IllegalStateException(result.output());
        }
        log.info("GDAL转换图层完成: mdbPath={}, layerName={}, outputPath={}", mdbPath, layerName, outputPath);
    }

    /**
     * 把宿主机路径转为GDAL容器内路径。
     *
     * @param hostPath 宿主机路径
     * @return GDAL容器内路径
     */
    public String toWorkerPath(Path hostPath) {
        Path relative = gisProperties.workRoot().toAbsolutePath().normalize()
                .relativize(hostPath.toAbsolutePath().normalize());
        return gisProperties.workerWorkRoot().replaceAll("/$", "") + "/" + relative.toString().replace('\\', '/');
    }

    /**
     * 创建PGeo访问MDB所需的ODBC数据源配置。
     *
     * @param mdbPath MDB宿主机路径
     * @return PGeo数据源配置
     */
    private PgeoDataSource createPgeoDataSource(Path mdbPath) {
        String workerMdbPath = toWorkerPath(mdbPath);
        String dsn = "pgeo";
        Path odbcIniPath = mdbPath.getParent().resolve("pgeo-odbc.ini");
        String content = "[" + dsn + "]\n"
                + "Driver=Microsoft Access Driver (*.mdb)\n"
                + "DBQ=" + workerMdbPath + "\n"
                + "Database=" + workerMdbPath + "\n";
        try {
            Files.writeString(odbcIniPath, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("创建PGeo ODBC配置失败: " + odbcIniPath, e);
        }
        return new PgeoDataSource(dsn, toWorkerPath(odbcIniPath));
    }

    private CommandResult run(List<String> command) {
        CommandResult result = run(command, gisProperties.dockerApiVersion());
        String maxApiVersion = parseDockerMaxApiVersion(result.output());
        if (result.exitCode() != 0 && maxApiVersion != null) {
            log.warn("Docker API版本不兼容，重试命令: maxApiVersion={}, command={}", maxApiVersion, command);
            return run(command, maxApiVersion);
        }
        return result;
    }

    private CommandResult run(List<String> command, String dockerApiVersion) {
        try {
            long start = System.currentTimeMillis();
            log.debug("执行命令: dockerApiVersion={}, command={}", dockerApiVersion, command);
            ProcessBuilder processBuilder = new ProcessBuilder(command).redirectErrorStream(true);
            if (dockerApiVersion != null && !dockerApiVersion.isBlank()) {
                processBuilder.environment().put("DOCKER_API_VERSION", dockerApiVersion);
            }
            Process process = processBuilder.start();
            boolean finished = process.waitFor(gisProperties.commandTimeoutSeconds(), TimeUnit.SECONDS);
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!finished) {
                process.destroyForcibly();
                log.error("命令超时: timeoutSeconds={}, command={}", gisProperties.commandTimeoutSeconds(), command);
                throw new IllegalStateException("命令超时: " + String.join(" ", command));
            }
            log.debug("命令执行完成: exitCode={}, costMs={}, command={}",
                    process.exitValue(), System.currentTimeMillis() - start, command);
            return new CommandResult(process.exitValue(), output);
        } catch (IOException e) {
            log.error("执行命令失败: command={}", command, e);
            throw new IllegalStateException("执行命令失败: " + String.join(" ", command), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("执行命令被中断: command={}", command, e);
            throw new IllegalStateException("执行命令被中断: " + String.join(" ", command), e);
        }
    }

    private String parseDockerMaxApiVersion(String output) {
        Matcher matcher = DOCKER_MAX_API_VERSION_PATTERN.matcher(output);
        return matcher.find() ? matcher.group(1) : null;
    }

    private List<String> parseLayerNames(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode layers = root.path("layers");
            List<String> names = new ArrayList<>();
            if (layers.isArray()) {
                for (JsonNode layer : layers) {
                    String name = layer.path("name").asText(null);
                    if (name != null && !name.isBlank()) {
                        names.add(name);
                    }
                }
            }
            return names;
        } catch (IOException e) {
            throw new IllegalStateException("解析GDAL图层JSON失败", e);
        }
    }

    /**
     * PGeo数据源信息。
     *
     * @param dsn ODBC数据源名称
     * @param workerOdbcIniPath GDAL容器内ODBC配置路径
     */
    private record PgeoDataSource(String dsn, String workerOdbcIniPath) {
    }
}
