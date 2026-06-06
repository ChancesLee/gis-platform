package com.leebylee.gisplatform.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 断点续传初始化请求。
 *
 * @param scope 上传业务范围
 * @param fileName 文件名
 * @param totalSize 文件总字节数
 * @param lastModified 文件最后修改时间
 */
public record UploadInitRequest(
        @NotBlank String scope,
        @NotBlank String fileName,
        @Min(1) long totalSize,
        long lastModified
) {
}
