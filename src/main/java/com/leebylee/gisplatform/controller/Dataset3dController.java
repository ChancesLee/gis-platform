package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.model.ApiResult;
import com.leebylee.gisplatform.model.Dataset3dVo;
import com.leebylee.gisplatform.model.OsgbImportPathRequest;
import com.leebylee.gisplatform.service.Dataset3dService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * 三维数据集接口。
 */
@RestController
@RequestMapping("/api/gis/3d-datasets")
public class Dataset3dController {

    private final Dataset3dService dataset3dService;

    /**
     * 创建三维数据集接口。
     *
     * @param dataset3dService 三维数据集服务
     */
    public Dataset3dController(Dataset3dService dataset3dService) {
        this.dataset3dService = dataset3dService;
    }

    /**
     * 上传并发布3D Tiles zip。
     *
     * @param file 3D Tiles zip文件
     * @return 三维数据集
     */
    @PostMapping("/import")
    public ApiResult<Dataset3dVo> import3dTiles(@RequestParam("file") MultipartFile file) {
        return ApiResult.ok(dataset3dService.importAuto(file));
    }

    /**
     * 上传OSGB zip并转换发布3D Tiles。
     *
     * @param file OSGB zip文件
     * @return 三维数据集
     */
    @PostMapping("/import-osgb")
    public ApiResult<Dataset3dVo> importOsgbZip(@RequestParam("file") MultipartFile file) {
        return ApiResult.ok(dataset3dService.importOsgbZip(file));
    }

    /**
     * 导入OSGB本地目录并转换发布3D Tiles。
     *
     * @param request OSGB本地目录导入请求
     * @return 三维数据集
     */
    @PostMapping("/import-osgb-path")
    public ApiResult<Dataset3dVo> importOsgbPath(@Valid @RequestBody OsgbImportPathRequest request) {
        return ApiResult.ok(dataset3dService.importOsgbPath(Path.of(request.path())));
    }

    /**
     * 查询三维数据集列表。
     *
     * @return 三维数据集列表
     */
    @GetMapping
    public ApiResult<List<Dataset3dVo>> list() {
        return ApiResult.ok(dataset3dService.list());
    }

    /**
     * 批量上传并自动发布3D Tiles zip或OSGB zip。
     *
     * @param files 3D Tiles zip或OSGB zip文件列表
     * @return 三维数据集列表
     */
    @PostMapping("/import-batch")
    public ApiResult<List<Dataset3dVo>> importBatch(@RequestParam("files") MultipartFile[] files) {
        return ApiResult.ok(dataset3dService.importBatch(Arrays.asList(files)));
    }
}
