package com.leebylee.gisplatform.service;

import com.leebylee.gisplatform.config.GisProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OSGB转换容器命令服务。
 */
@Service
public class OsgbCommandService {

    private static final Logger log = LoggerFactory.getLogger(OsgbCommandService.class);
    private static final Pattern DOCKER_MAX_API_VERSION_PATTERN =
            Pattern.compile("Maximum supported API version is ([0-9.]+)");

    private final GisProperties gisProperties;

    /**
     * 创建OSGB转换容器命令服务。
     *
     * @param gisProperties GIS配置
     */
    public OsgbCommandService(GisProperties gisProperties) {
        this.gisProperties = gisProperties;
    }

    /**
     * 转换OSGB目录到3D Tiles目录。
     *
     * @param inputPath OSGB宿主机输入目录
     * @param outputPath 3D Tiles宿主机输出目录
     */
    public void convertTo3dTiles(Path inputPath, Path outputPath) {
        log.info("开始OSGB转换命令: inputPath={}, outputPath={}, workerInput={}, workerOutput={}",
                inputPath, outputPath, toWorkerPath(inputPath), toWorkerPath(outputPath));
        CommandResult result = run(List.of("docker", "exec", gisProperties.osgbConverterContainerName(),
                "/bin/bash", "-lc", "cd /3dtiles && export LD_LIBRARY_PATH=./lib && "
                        + "./target/release/_3dtile --format osgb --input "
                        + quote(toWorkerPath(inputPath)) + " --output " + quote(toWorkerPath(outputPath))));
        if (result.exitCode() != 0) {
            log.error("OSGB转换命令失败: inputPath={}, outputPath={}, exitCode={}, output={}",
                    inputPath, outputPath, result.exitCode(), result.output());
            throw new IllegalStateException(result.output());
        }
        log.info("OSGB转换命令完成: inputPath={}, outputPath={}", inputPath, outputPath);
    }

    /**
     * 把宿主机路径转为转换容器内路径。
     *
     * @param hostPath 宿主机路径
     * @return 转换容器内路径
     */
    public String toWorkerPath(Path hostPath) {
        Path relative = gisProperties.workRoot().toAbsolutePath().normalize()
                .relativize(hostPath.toAbsolutePath().normalize());
        return gisProperties.workerWorkRoot().replaceAll("/$", "") + "/" + relative.toString().replace('\\', '/');
    }

    private CommandResult run(List<String> command) {
        CommandResult result = run(command, gisProperties.dockerApiVersion());
        String maxApiVersion = parseDockerMaxApiVersion(result.output());
        if (result.exitCode() != 0 && maxApiVersion != null) {
            log.warn("Docker API版本不兼容，重试OSGB转换命令: maxApiVersion={}, command={}", maxApiVersion, command);
            return run(command, maxApiVersion);
        }
        return result;
    }

    private CommandResult run(List<String> command, String dockerApiVersion) {
        try {
            long start = System.currentTimeMillis();
            log.debug("执行OSGB转换命令: dockerApiVersion={}, command={}", dockerApiVersion, command);
            ProcessBuilder processBuilder = new ProcessBuilder(command).redirectErrorStream(true);
            if (dockerApiVersion != null && !dockerApiVersion.isBlank()) {
                processBuilder.environment().put("DOCKER_API_VERSION", dockerApiVersion);
            }
            Process process = processBuilder.start();
            boolean finished = process.waitFor(gisProperties.commandTimeoutSeconds(), TimeUnit.SECONDS);
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!finished) {
                process.destroyForcibly();
                log.error("OSGB转换命令超时: timeoutSeconds={}, command={}", gisProperties.commandTimeoutSeconds(), command);
                throw new IllegalStateException("命令超时: " + String.join(" ", command));
            }
            log.debug("OSGB转换命令执行完成: exitCode={}, costMs={}, command={}",
                    process.exitValue(), System.currentTimeMillis() - start, command);
            return new CommandResult(process.exitValue(), output);
        } catch (IOException e) {
            log.error("执行OSGB转换命令失败: command={}", command, e);
            throw new IllegalStateException("执行命令失败: " + String.join(" ", command), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("执行OSGB转换命令被中断: command={}", command, e);
            throw new IllegalStateException("执行命令被中断: " + String.join(" ", command), e);
        }
    }

    private String parseDockerMaxApiVersion(String output) {
        Matcher matcher = DOCKER_MAX_API_VERSION_PATTERN.matcher(output);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String quote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
