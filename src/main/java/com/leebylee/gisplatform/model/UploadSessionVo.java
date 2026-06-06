package com.leebylee.gisplatform.model;

import java.util.List;

/**
 * 断点续传会话视图。
 *
 * @param sessionId 上传会话ID
 * @param scope 上传业务范围
 * @param fileName 文件名
 * @param totalSize 文件总字节数
 * @param chunkSize 分片字节数
 * @param totalChunks 分片总数
 * @param uploadedChunks 已上传分片索引
 * @param status 会话状态
 * @param result 处理结果
 */
public record UploadSessionVo(
        String sessionId,
        String scope,
        String fileName,
        long totalSize,
        long chunkSize,
        int totalChunks,
        List<Integer> uploadedChunks,
        String status,
        Object result
) {
}
