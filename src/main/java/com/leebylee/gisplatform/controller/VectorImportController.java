package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.model.ApiResult;
import com.leebylee.gisplatform.model.ImportTaskVo;
import com.leebylee.gisplatform.service.VectorImportService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;

/**
 * 二维矢量导入接口。
 */
@RestController
@RequestMapping("/api/gis/vector")
public class VectorImportController {

    private final VectorImportService vectorImportService;

    /**
     * 创建二维矢量导入接口。
     *
     * @param vectorImportService 二维矢量导入服务
     */
    public VectorImportController(VectorImportService vectorImportService) {
        this.vectorImportService = vectorImportService;
    }

    /**
     * 上传并导入MDB文件。
     *
     * @param file MDB文件
     * @return 导入任务
     */
    @PostMapping("/import")
    public ApiResult<ImportTaskVo> importMdb(@RequestParam("file") MultipartFile file) {
        return ApiResult.ok(vectorImportService.importMdb(file));
    }

    /**
     * 批量上传并导入MDB文件或包含MDB的zip文件。
     *
     * @param files MDB文件或包含MDB的zip文件
     * @return 导入任务列表
     */
    @PostMapping("/import-batch")
    public ApiResult<List<ImportTaskVo>> importBatch(@RequestParam("files") MultipartFile[] files) {
        return ApiResult.ok(vectorImportService.importBatch(Arrays.asList(files)));
    }
}
