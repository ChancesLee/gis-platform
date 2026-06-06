package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.model.ApiResult;
import com.leebylee.gisplatform.model.LayerVo;
import com.leebylee.gisplatform.service.PostgisSpatialRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 图层查询接口。
 */
@RestController
@RequestMapping("/api/gis/layers")
public class LayerController {

    private final PostgisSpatialRepository postgisSpatialRepository;

    /**
     * 创建图层查询接口。
     *
     * @param postgisSpatialRepository PostGIS空间数据仓储
     */
    public LayerController(PostgisSpatialRepository postgisSpatialRepository) {
        this.postgisSpatialRepository = postgisSpatialRepository;
    }

    /**
     * 查询图层列表。
     *
     * @return 图层列表
     */
    @GetMapping
    public ApiResult<List<LayerVo>> list() {
        return ApiResult.ok(postgisSpatialRepository.listLayers());
    }

    /**
     * 按范围查询图层要素。
     *
     * @param layerId 图层ID
     * @param bbox 查询范围，格式minx,miny,maxx,maxy
     * @return GeoJSON字符串
     */
    @GetMapping("/{layerId}/features")
    public String features(@PathVariable String layerId, @RequestParam String bbox) {
        String[] parts = bbox.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException("bbox格式错误，应为 minx,miny,maxx,maxy");
        }
        return postgisSpatialRepository.queryFeatures(layerId,
                Double.parseDouble(parts[0]),
                Double.parseDouble(parts[1]),
                Double.parseDouble(parts[2]),
                Double.parseDouble(parts[3]));
    }
}
