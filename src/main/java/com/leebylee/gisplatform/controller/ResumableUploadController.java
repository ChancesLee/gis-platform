package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.model.ApiResult;
import com.leebylee.gisplatform.model.UploadInitRequest;
import com.leebylee.gisplatform.model.UploadSessionVo;
import com.leebylee.gisplatform.service.ResumableUploadService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 断点续传接口。
 */
@RestController
@RequestMapping("/api/gis/uploads")
public class ResumableUploadController {

    private final ResumableUploadService resumableUploadService;

    /**
     * 创建断点续传接口。
     *
     * @param resumableUploadService 断点续传服务
     */
    public ResumableUploadController(ResumableUploadService resumableUploadService) {
        this.resumableUploadService = resumableUploadService;
    }

    /**
     * 初始化上传会话。
     *
     * @param request 初始化请求
     * @return 上传会话
     */
    @PostMapping("/init")
    public ApiResult<UploadSessionVo> init(@Valid @RequestBody UploadInitRequest request) {
        return ApiResult.ok(resumableUploadService.init(request));
    }

    /**
     * 查询上传会话状态。
     *
     * @param sessionId 上传会话ID
     * @return 上传会话
     */
    @GetMapping("/{sessionId}")
    public ApiResult<UploadSessionVo> status(@PathVariable String sessionId) {
        return ApiResult.ok(resumableUploadService.status(sessionId));
    }

    /**
     * 上传分片。
     *
     * @param sessionId 上传会话ID
     * @param chunkIndex 分片索引
     * @param chunk 分片文件
     * @return 上传会话
     */
    @PostMapping("/{sessionId}/chunks")
    public ApiResult<UploadSessionVo> uploadChunk(@PathVariable String sessionId,
                                                  @RequestParam("chunkIndex") int chunkIndex,
                                                  @RequestParam("chunk") MultipartFile chunk) {
        return ApiResult.ok(resumableUploadService.uploadChunk(sessionId, chunkIndex, chunk));
    }

    /**
     * 完成上传并开始业务处理。
     *
     * @param sessionId 上传会话ID
     * @return 业务处理结果
     */
    @PostMapping("/{sessionId}/complete")
    public ApiResult<Object> complete(@PathVariable String sessionId) {
        return ApiResult.ok(resumableUploadService.complete(sessionId));
    }
}
