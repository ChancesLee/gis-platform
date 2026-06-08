<template>
    <section class="architecture-panel" :class="{hidden: !visible}" aria-label="项目整体架构图">
        <div class="architecture-head">
            <div>
                <p class="eyebrow">SYSTEM ARCHITECTURE</p>
                <h2>项目整体架构</h2>
            </div>
            <span>分离开发 / 一体部署</span>
        </div>

        <div class="architecture-flow">
            <div class="arch-node client">
                <b>Vue 前端</b>
                <span>上传、断点续传、任务回显、OpenLayers 二维预览、Cesium 三维预览</span>
            </div>
            <div class="arch-arrow" aria-hidden="true"></div>
            <div class="arch-node api">
                <b>gis-api</b>
                <span>REST API / Service / Repository / Mapper</span>
            </div>
            <div class="arch-arrow" aria-hidden="true"></div>
            <div class="arch-node worker">
                <b>转换容器</b>
                <span>gdal / osgb-converter</span>
            </div>
        </div>

        <div class="architecture-lanes">
            <div v-for="lane in lanes" :key="lane.title" class="arch-lane" :class="lane.className">
                <div class="lane-title">
                    <strong>{{ lane.title }}</strong>
                    <span>{{ lane.badge }}</span>
                </div>
                <div class="lane-steps">
                    <div v-for="step in lane.steps" :key="step.title" class="lane-step">
                        <div class="lane-pop">
                            <b>{{ step.title }}</b>
                            <span>{{ step.text }}</span>
                        </div>
                    </div>
                </div>
            </div>
        </div>

        <div class="architecture-storage">
            <div v-for="node in storage" :key="node.title" class="storage-node">
                <b>{{ node.title }}</b>
                <span>{{ node.text }}</span>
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

const lanes = [
    {
        title: "二维 MDB 导入链路",
        badge: ".mdb / .zip / resumable",
        className: "vector-lane",
        steps: [
            {title: "接收上传", text: "前端提交 .mdb 或批量 zip"},
            {title: "落工作区", text: "保存到 raw/vector/{taskId}"},
            {title: "归档原始文件", text: "上传 source.mdb 到 MinIO"},
            {title: "识别并转换", text: "ogrinfo 读图层，ogr2ogr 转 4326"},
            {title: "生成中间结果", text: "输出 GeoJSONSeq"},
            {title: "写入空间库", text: "要素几何入 gis_feature.geom"},
            {title: "发布二维预览", text: "bbox 查询返回 GeoJSON"}
        ]
    },
    {
        title: "三维数据发布链路",
        badge: "3D Tiles / OSGB / resumable",
        className: "dataset-lane",
        steps: [
            {title: "接收数据包", text: "上传 3D Tiles zip 或 OSGB zip"},
            {title: "落三维工作区", text: "写入 raw/3dtiles 或 raw/osgb"},
            {title: "保存原始数据", text: "MinIO 持久化原始目录"},
            {title: "判断处理方式", text: "有 tileset 直接解压，无则 OSGB 转换"},
            {title: "生成发布目录", text: "产物写到 public/3dtiles/{datasetId}"},
            {title: "同步瓦片对象", text: "tileset、b3dm、json 上传 MinIO"},
            {title: "发布三维预览", text: "API 代理 tileset.json 给 Cesium"}
        ]
    }
];

const storage = [
    {title: "MySQL master", text: "导入任务、图层元数据、三维数据集元数据"},
    {title: "PostGIS spatial", text: "gis_feature.geom / bbox 空间查询"},
    {title: "MinIO", text: "raw、processed、3dtiles 对象持久化"},
    {title: "Docker Work Root", text: "本机临时转换工作区 /work 与 /data/work"}
];
</script>
