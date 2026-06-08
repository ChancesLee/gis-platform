<template>
    <article class="upload-card" :class="`${scope}-card`">
        <div class="card-top">
            <div>
                <p class="eyebrow">{{ eyebrow }}</p>
                <h2>{{ title }}</h2>
                <p>{{ description }}</p>
                <p class="upload-limit">{{ limitText }}</p>
            </div>
            <span class="format-chip">{{ chip }}</span>
        </div>

        <div class="mode-switch" role="tablist" :aria-label="`${title}模式`">
            <button class="mode" :class="{active: mode === 'single'}" type="button" @click="mode = 'single'">单文件</button>
            <button class="mode" :class="{active: mode === 'batch'}" type="button" @click="mode = 'batch'">批量</button>
        </div>

        <label class="dropzone" :class="{active: mode === 'single', dragging: dragging === 'single'}" @dragover.prevent="dragging = 'single'" @dragleave.prevent="dragging = ''" @drop.prevent="onDrop($event, 'single')">
            <input ref="singleInput" type="file" :accept="accept" @change="onPick($event, 'single')">
            <span class="drop-icon">{{ singleIcon }}</span>
            <strong>{{ singleTitle }}</strong>
            <small>{{ fileText.single }}</small>
        </label>

        <label class="dropzone" :class="{active: mode === 'batch', dragging: dragging === 'batch'}" @dragover.prevent="dragging = 'batch'" @dragleave.prevent="dragging = ''" @drop.prevent="onDrop($event, 'batch')">
            <input ref="batchInput" type="file" :accept="accept" multiple @change="onPick($event, 'batch')">
            <span class="drop-icon">{{ batchIcon }}</span>
            <strong>{{ batchTitle }}</strong>
            <small>{{ fileText.batch }}</small>
        </label>

        <button class="action-button" type="button" :disabled="busy" @click="submit">{{ actionText }}</button>

        <div class="pipeline">
            <div class="pipe-step" :class="stepClass('upload')"><b>01</b><span>上传</span></div>
            <div class="pipe-step" :class="stepClass('parse')"><b>02</b><span>{{ parseText }}</span></div>
            <div class="pipe-step" :class="stepClass('done')"><b>03</b><span>结果</span></div>
        </div>

        <div class="progress-panel">
            <div class="progress-row">
                <span>上传进度</span>
                <b>{{ uploadPercent }}%</b>
                <i><em :style="{width: `${uploadPercent}%`}"></em></i>
            </div>
            <div class="progress-row">
                <span>{{ parseProgressText }}</span>
                <b>{{ parsePercent }}%</b>
                <i><em :style="{width: `${parsePercent}%`}"></em></i>
            </div>
        </div>

        <div class="status-log">{{ log }}</div>
        <div class="result-list">
            <section v-for="item in results" :key="resultKey(item)" class="result-card" :class="{failed: isFailed(item)}">
                <template v-if="scope === 'vector'">
                    <h3>{{ item.status || "UNKNOWN" }}</h3>
                    <div class="kv-grid">
                        <b>taskId</b><span>{{ item.taskId || "-" }}</span>
                        <b>message</b><span>{{ item.message || "-" }}</span>
                    </div>
                </template>
                <template v-else>
                    <h3>{{ item.name || "未命名三维数据" }}</h3>
                    <div class="kv-grid">
                        <b>datasetId</b><span>{{ item.id || "-" }}</span>
                        <b>类型</b><span>{{ item.dataType || "-" }}</span>
                        <b>状态</b><span>{{ item.status || "-" }}</span>
                        <b>代理地址</b><span>{{ proxyUrl(item) || "-" }}</span>
                        <b>返回地址</b><span>{{ tilesetUrl(item) || "-" }}</span>
                    </div>
                    <div class="link-row">
                        <button v-if="tilesetUrl(item)" type="button" @click="$emit('preview-dataset', item.name || item.id || '未命名三维数据', tilesetUrl(item))">预览三维</button>
                    </div>
                </template>
            </section>
        </div>
    </article>
</template>

<script setup>
import {reactive, ref} from "vue";
import {formatSize} from "../utils/format";

const props = defineProps({
    scope: {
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
    description: {
        type: String,
        required: true
    },
    limitText: {
        type: String,
        required: true
    },
    chip: {
        type: String,
        required: true
    },
    accept: {
        type: String,
        required: true
    },
    actionText: {
        type: String,
        required: true
    },
    parseText: {
        type: String,
        required: true
    },
    parseProgressText: {
        type: String,
        required: true
    },
    log: {
        type: String,
        required: true
    },
    uploadPercent: {
        type: Number,
        required: true
    },
    parsePercent: {
        type: Number,
        required: true
    },
    phase: {
        type: String,
        required: true
    },
    busy: {
        type: Boolean,
        default: false
    },
    results: {
        type: Array,
        default: () => []
    }
});

const emit = defineEmits(["upload", "preview-dataset"]);
const mode = ref("single");
const dragging = ref("");
const files = reactive({single: [], batch: []});
const fileText = reactive({single: "未选择文件", batch: "未选择文件"});
const singleInput = ref(null);
const batchInput = ref(null);
const singleIcon = props.scope === "vector" ? "2D" : "3D";
const batchIcon = props.scope === "vector" ? "2D+" : "3D+";
const singleTitle = props.scope === "vector" ? "拖入或选择二维文件" : "拖入或选择三维 zip";
const batchTitle = props.scope === "vector" ? "拖入或选择多个二维文件" : "拖入或选择多个三维 zip";

function onPick(event, targetMode) {
    setFiles(targetMode, Array.from(event.target.files || []));
}

function onDrop(event, targetMode) {
    dragging.value = "";
    setFiles(targetMode, Array.from(event.dataTransfer.files || []));
}

function setFiles(targetMode, selected) {
    files[targetMode] = selected;
    fileText[targetMode] = selected.length === 0 ? "未选择文件" : selected.map(file => `${file.name} (${formatSize(file.size)})`).join(" / ");
}

function submit() {
    emit("upload", props.scope, files[mode.value], mode.value === "batch");
}

function stepClass(step) {
    if (props.phase === step) {
        return "active";
    }
    if (props.phase === "parse" && step === "upload") {
        return "done";
    }
    if (props.phase === "done" && step !== "done") {
        return "done";
    }
    if (props.phase === "done" && step === "done") {
        return "done";
    }
    return "";
}

function isFailed(item) {
    return String(item.status || "").startsWith("FAILED");
}

function proxyUrl(item) {
    return item.id ? `/api/gis/objects/3dtiles/${encodeURIComponent(item.id)}/tileset.json` : "";
}

function tilesetUrl(item) {
    return item.tilesetUrl || proxyUrl(item);
}

function resultKey(item) {
    return item.id || item.taskId || item.name || JSON.stringify(item);
}
</script>
