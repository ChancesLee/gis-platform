<template>
    <section class="preview-panel">
        <div class="preview-head">
            <div>
                <p class="eyebrow">MAP PREVIEW</p>
                <h2>二维 / 三维预览</h2>
            </div>
            <div class="preview-actions">
                <button class="ghost-button" :class="{active: mode === '2d'}" type="button" @click="$emit('switch-mode', '2d')">二维</button>
                <button class="ghost-button" :class="{active: mode === '3d'}" type="button" @click="$emit('switch-mode', '3d')">三维</button>
            </div>
        </div>
        <div class="map-wrap">
            <div class="map-stack">
                <div id="map" class="map-canvas"></div>
                <div id="cesiumMap" class="map-canvas cesium-canvas" :class="{hidden: mode !== '3d'}"></div>
            </div>
            <div class="map-sidebar">
                <div class="map-stat">
                    <span>当前二维图层</span>
                    <strong>{{ activeLayerName || "未选择" }}</strong>
                </div>
                <div class="map-stat">
                    <span>当前三维数据</span>
                    <strong>{{ activeDatasetName || "未选择" }}</strong>
                </div>
                <div class="status-log">{{ log }}</div>
            </div>
        </div>
    </section>
</template>

<script setup>
defineProps({
    mode: {
        type: String,
        required: true
    },
    activeLayerName: {
        type: String,
        default: ""
    },
    activeDatasetName: {
        type: String,
        default: ""
    },
    log: {
        type: String,
        required: true
    }
});

defineEmits(["switch-mode"]);
</script>
