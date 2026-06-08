<template>
    <article class="inventory-panel">
        <div class="inventory-head">
            <div>
                <p class="eyebrow">{{ eyebrow }}</p>
                <h2>{{ title }}</h2>
            </div>
            <button class="ghost-button" type="button" @click="$emit('refresh')">刷新</button>
        </div>
        <div class="table-list">
            <div v-if="loading" class="table-empty">{{ loadingText }}</div>
            <div v-else-if="error" class="table-empty">{{ title }}加载失败：{{ error }}</div>
            <div v-else-if="items.length === 0" class="table-empty">{{ emptyText }}</div>
            <template v-else>
                <section v-for="item in items" :key="item.id || item.name" class="table-row">
                    <div class="table-title">
                        <strong>{{ item.name || item.id }}</strong>
                        <span v-if="type === 'layer'">layerId: {{ item.id }} / {{ item.geomType || "-" }} / features: {{ item.featureCount ?? 0 }}</span>
                        <span v-else>datasetId: {{ item.id }} / {{ item.dataType || "-" }}</span>
                    </div>
                    <div class="link-row">
                        <template v-if="type === 'layer'">
                            <button type="button" @click="$emit('preview-layer', item)">预览</button>
                        </template>
                        <template v-else>
                            <span class="mini-badge" :class="{failed: isFailed(item)}">{{ item.status || "-" }}</span>
                            <button v-if="item.id && !isFailed(item)" type="button" @click="$emit('preview-dataset', item)">预览</button>
                        </template>
                    </div>
                </section>
            </template>
        </div>
    </article>
</template>

<script setup>
defineProps({
    type: {
        type: String,
        required: true
    },
    eyebrow: {
        type: String,
        required: true
    },
    title: {
        type: String,
        required: true
    },
    items: {
        type: Array,
        default: () => []
    },
    loading: {
        type: Boolean,
        default: false
    },
    error: {
        type: String,
        default: ""
    },
    loadingText: {
        type: String,
        required: true
    },
    emptyText: {
        type: String,
        required: true
    }
});

defineEmits(["refresh", "preview-layer", "preview-dataset"]);

function isFailed(item) {
    return String(item.status || "").startsWith("FAILED");
}
</script>
