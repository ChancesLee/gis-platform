package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.service.ObjectStorageService;
import io.minio.StatObjectResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;

/**
 * 对象代理接口。
 */
@RestController
@RequestMapping("/api/gis/objects")
public class ObjectController {

    private final ObjectStorageService objectStorageService;

    /**
     * 创建对象代理接口。
     *
     * @param objectStorageService 对象存储服务
     */
    public ObjectController(ObjectStorageService objectStorageService) {
        this.objectStorageService = objectStorageService;
    }

    /**
     * 读取对象。
     *
     * @param objectKey 对象Key
     * @param response HTTP响应
     */
    @GetMapping("/{*objectKey}")
    public void getObject(@PathVariable String objectKey, HttpServletResponse response) throws IOException {
        String normalizedKey = objectStorageService.normalizeObjectKey(objectKey);
        StatObjectResponse stat = objectStorageService.statObject(normalizedKey);
        response.setContentType(stat.contentType() == null ? "application/octet-stream" : stat.contentType());
        response.setContentLengthLong(stat.size());
        try (InputStream inputStream = objectStorageService.getObject(normalizedKey)) {
            StreamUtils.copy(inputStream, response.getOutputStream());
        }
    }
}
