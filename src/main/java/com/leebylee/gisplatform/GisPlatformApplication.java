package com.leebylee.gisplatform;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * GIS平台应用入口。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("com.leebylee.gisplatform.mapper")
public class GisPlatformApplication {

    /**
     * 启动GIS平台应用。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(GisPlatformApplication.class, args);
    }
}
