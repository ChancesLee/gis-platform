package com.leebylee.gisplatform.model;

import jakarta.validation.constraints.NotBlank;

/**
 * OSGB本地目录导入请求。
 *
 * @param path OSGB本地目录路径
 */
public record OsgbImportPathRequest(
        @NotBlank(message = "OSGB目录路径不能为空")
        String path
) {
}
