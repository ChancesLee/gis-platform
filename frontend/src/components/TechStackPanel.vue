<template>
    <section class="tech-stack-panel" :class="{hidden: !visible}" aria-label="技术栈">
        <div v-for="group in groups" :key="group.title" class="tech-stack-column">
            <p class="eyebrow">{{ group.eyebrow }}</p>
            <h2>{{ group.title }}</h2>
            <div class="tech-tags">
                <span v-for="item in group.items" :key="item.name">
                    <img v-if="item.icon" :class="item.className" :src="item.icon" alt="">
                    <i v-else class="tech-letter" aria-hidden="true">{{ item.letter }}</i>
                    {{ item.name }}
                </span>
            </div>
        </div>
    </section>
</template>

<script setup>
defineProps({
    visible: {
        type: Boolean,
        default: false
    }
});

const groups = [
    {
        eyebrow: "FRONTEND",
        title: "前端",
        items: [
            {name: "Vue", icon: "/assets/icons/javascript.svg"},
            {name: "Vite", icon: "/assets/icons/javascript.svg"},
            {name: "OpenLayers", icon: "/assets/icons/openlayers.svg"},
            {name: "CesiumJS", icon: "/assets/icons/cesium.svg"},
            {name: "OL-Cesium", icon: "/assets/icons/cesium.svg"}
        ]
    },
    {
        eyebrow: "BACKEND",
        title: "后端",
        items: [
            {name: "Java 17", icon: "/assets/icons/openjdk.svg"},
            {name: "Spring Boot 3.3.6", icon: "/assets/icons/springboot.svg"},
            {name: "Spring Web", icon: "/assets/icons/spring.svg"},
            {name: "MyBatis-Plus", icon: "/assets/icons/mybatis-logo.png", className: "tech-icon-crop"},
            {name: "Maven", icon: "/assets/icons/apachemaven.svg"}
        ]
    },
    {
        eyebrow: "GIS / STORAGE",
        title: "数据与服务",
        items: [
            {name: "PostGIS", icon: "/assets/icons/postgis.png"},
            {name: "GDAL", icon: "/assets/icons/gdal.svg"},
            {name: "MinIO", icon: "/assets/icons/minio.svg"},
            {name: "Docker", icon: "/assets/icons/docker.svg"},
            {name: "3D Tiles", letter: "3D"},
            {name: "OSGB", letter: "OS"}
        ]
    }
];
</script>
