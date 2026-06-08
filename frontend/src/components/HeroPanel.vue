<template>
    <section class="hero">
        <div class="hero-copy">
            <p class="eyebrow">GIS DATA OPS</p>
            <h2>二维矢量与三维瓦片数据运营维护平台</h2>
            <p class="hero-subtitle">上传、解析、转换、发布结果统一回显。二维自动生成图层，三维自动生成 API 代理 tileset 地址。</p>
            <div class="hero-actions">
                <button class="ghost-button" type="button" :class="{active: techVisible}" @click="$emit('toggle-tech')">技术栈</button>
                <button class="ghost-button" type="button" :class="{active: architectureVisible}" @click="$emit('toggle-architecture')">架构图</button>
            </div>
        </div>
        <div class="hero-metrics" aria-label="系统指标">
            <div class="metric">
                <span>Vector</span>
                <strong>{{ layerCount }}</strong>
                <small>published layers</small>
            </div>
            <div class="metric">
                <span>3D</span>
                <strong>{{ datasetCount }}</strong>
                <small>datasets</small>
            </div>
            <div class="metric live">
                <span>API</span>
                <strong>8080</strong>
                <small>proxy ready</small>
            </div>
        </div>
    </section>
</template>

<script setup>
defineProps({
    layerCount: {
        type: [Number, String],
        default: "--"
    },
    datasetCount: {
        type: [Number, String],
        default: "--"
    },
    techVisible: {
        type: Boolean,
        default: false
    },
    architectureVisible: {
        type: Boolean,
        default: false
    }
});

defineEmits(["toggle-tech", "toggle-architecture"]);
</script>
