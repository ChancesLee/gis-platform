<template>
    <main class="app-shell">
        <HeroPanel
            :layer-count="layers.length"
            :dataset-count="datasets.length"
            :tech-visible="techVisible"
            :architecture-visible="architectureVisible"
            @toggle-tech="techVisible = !techVisible"
            @toggle-architecture="architectureVisible = !architectureVisible"
        />
        <TechStackPanel :visible="techVisible"/>
        <ArchitecturePanel :visible="architectureVisible"/>

        <section class="workspace">
            <UploadCard
                scope="vector"
                eyebrow="2D VECTOR"
                title="二维数据上传"
                description="支持 .mdb 和包含多个 .mdb 的 zip。"
                limit-text="单文件最大 2GB；批量最多 20 个文件且总量 4GB。支持断点续传。"
                chip="MDB / ZIP"
                accept=".mdb,.zip"
                action-text="开始导入"
                parse-text="解析入库"
                parse-progress-text="解析进度"
                :log="upload.vector.log"
                :upload-percent="upload.vector.uploadPercent"
                :parse-percent="upload.vector.parsePercent"
                :phase="upload.vector.phase"
                :busy="upload.vector.busy"
                :results="upload.vector.results"
                @upload="submitResumableFiles"
            />
            <UploadCard
                scope="dataset"
                eyebrow="3D DATASET"
                title="三维数据上传"
                description="zip 内有 tileset.json 按 3D Tiles 发布；有 .osgb 按 OSGB 转换。"
                limit-text="单文件最大 8GB；批量最多 10 个文件且总量 16GB。支持断点续传。"
                chip="3D Tiles / OSGB"
                accept=".zip"
                action-text="开始发布"
                parse-text="转换发布"
                parse-progress-text="处理进度"
                :log="upload.dataset.log"
                :upload-percent="upload.dataset.uploadPercent"
                :parse-percent="upload.dataset.parsePercent"
                :phase="upload.dataset.phase"
                :busy="upload.dataset.busy"
                :results="upload.dataset.results"
                @upload="submitResumableFiles"
                @preview-dataset="previewDataset"
            />
        </section>

        <PreviewPanel
            :mode="previewMode"
            :active-layer-name="activeLayerName"
            :active-dataset-name="activeDatasetName"
            :log="mapLog"
            @switch-mode="switchPreviewMode"
        />

        <section class="inventory">
            <InventoryPanel
                type="layer"
                eyebrow="LAYER CATALOG"
                title="二维图层"
                :items="layers"
                :loading="layerLoading"
                :error="layerError"
                loading-text="加载图层..."
                empty-text="暂无图层。"
                @refresh="refreshLayers"
                @preview-layer="layer => previewLayer(layer.id, layer.name || layer.id)"
            />
            <InventoryPanel
                type="dataset"
                eyebrow="3D CATALOG"
                title="三维数据集"
                :items="datasets"
                :loading="datasetLoading"
                :error="datasetError"
                loading-text="加载三维数据集..."
                empty-text="暂无三维数据集。"
                @refresh="refreshDatasets"
                @preview-dataset="previewDatasetFromRow"
            />
        </section>
    </main>
    <div class="page-signature">By BruceLee</div>
</template>

<script setup>
import {nextTick, onMounted, reactive, ref} from "vue";
import HeroPanel from "./components/HeroPanel.vue";
import TechStackPanel from "./components/TechStackPanel.vue";
import ArchitecturePanel from "./components/ArchitecturePanel.vue";
import UploadCard from "./components/UploadCard.vue";
import PreviewPanel from "./components/PreviewPanel.vue";
import InventoryPanel from "./components/InventoryPanel.vue";
import {API, requestJson} from "./api/gisApi";
import {UPLOAD_LIMITS} from "./config/uploadLimits";
import {successItems, formatSize} from "./utils/format";

const OL_CESIUM_MODULE = "/vendor/olcs/2.22.1/lib/olcs.js";
const techVisible = ref(false);
const architectureVisible = ref(false);
const layers = ref([]);
const datasets = ref([]);
const layerLoading = ref(false);
const datasetLoading = ref(false);
const layerError = ref("");
const datasetError = ref("");
const previewMode = ref("2d");
const activeLayerName = ref("");
const activeDatasetName = ref("");
const mapLog = ref("选择图层或三维数据集后预览。");
const layerIds = ref(new Set());
const datasetIds = ref(new Set());

const upload = reactive({
    vector: createUploadState("等待二维文件。"),
    dataset: createUploadState("等待三维 zip。")
});

const mapState = {
    map: null,
    vectorSource: null,
    vectorLayer: null,
    ol3d: null,
    olCesiumPromise: null,
    cesiumViewer: null,
    tileset: null,
    activeLayer: null,
    loadLayerTimer: null,
    fitOnNextLoad: false,
    fullExtentLoad: false
};

onMounted(async () => {
    await nextTick();
    initPreview();
    refreshLayers();
    refreshDatasets();
});

function createUploadState(log) {
    return {
        busy: false,
        phase: "upload",
        uploadPercent: 0,
        parsePercent: 0,
        log,
        results: [],
        timer: null
    };
}

async function submitResumableFiles(scope, files, batch) {
    if (!files || files.length === 0) {
        setUploadLog(scope, batch ? "先选择批量文件。" : "先选择文件。");
        return;
    }
    const existingLayerIds = new Set(layerIds.value);
    const existingDatasetIds = new Set(datasetIds.value);
    const validationMessage = validateUploadFiles(scope, files, batch);
    if (validationMessage) {
        setUploadLog(scope, validationMessage);
        upload[scope].results = [];
        return;
    }
    resetProgress(scope);
    upload[scope].busy = true;
    setPipeline(scope, "upload");
    setUploadLog(scope, "已建立断点续传会话。");

    const totalBytes = files.reduce((sum, file) => sum + file.size, 0);
    let finishedBytes = 0;
    const results = [];
    try {
        for (const [index, file] of files.entries()) {
            const result = await uploadResumableFile(file, scope, index + 1, files.length, totalBytes, finishedBytes);
            results.push(result);
            finishedBytes += file.size;
        }
        setProgress(scope, "upload", 100);
        setProgress(scope, "parse", 100);
        setPipeline(scope, "done");
        const validItems = results.filter(Boolean);
        upload[scope].results = validItems;
        const failedMessage = firstFailedMessage(validItems);
        setUploadLog(scope, failedMessage || `处理完成，返回 ${validItems.length} 条结果。`);
        if (scope === "vector") {
            await refreshLayers(validItems, existingLayerIds);
        } else {
            await refreshDatasets(validItems, existingDatasetIds);
        }
    } catch (error) {
        stopParseProgress(scope);
        setPipeline(scope, "done");
        setUploadLog(scope, `${error.message}。同文件重新点击可继续上传。`);
        upload[scope].results = results.filter(Boolean);
    } finally {
        upload[scope].busy = false;
    }
}

async function uploadResumableFile(file, scope, fileIndex, fileTotal, totalBytes, finishedBytes) {
    const session = await resolveUploadSession(scope, file);
    if (session.status === "COMPLETED" && session.result) {
        localStorage.removeItem(uploadSessionKey(scope, file));
        setProgress(scope, "upload", Math.round(((finishedBytes + file.size) / totalBytes) * 100));
        return session.result;
    }
    const uploadedChunks = new Set(session.uploadedChunks || []);
    setUploadLog(scope, `${fileIndex}/${fileTotal} 上传 ${file.name}，已存在 ${uploadedChunks.size}/${session.totalChunks} 个分片。`);
    for (let chunkIndex = 0; chunkIndex < session.totalChunks; chunkIndex++) {
        const start = chunkIndex * session.chunkSize;
        const end = Math.min(file.size, start + session.chunkSize);
        if (!uploadedChunks.has(chunkIndex)) {
            const formData = new FormData();
            formData.append("chunkIndex", String(chunkIndex));
            formData.append("chunk", file.slice(start, end), `${chunkIndex}.part`);
            const payload = await requestJson(API.uploadChunk(session.sessionId), {
                method: "POST",
                body: formData
            });
            if (payload.code !== 0) {
                throw new Error(payload.message || "上传分片失败");
            }
        }
        const uploadedBytes = Math.min(file.size, end);
        setProgress(scope, "upload", Math.round(((finishedBytes + uploadedBytes) / totalBytes) * 100));
    }
    setPipeline(scope, "parse");
    setUploadLog(scope, scope === "vector"
        ? `${fileIndex}/${fileTotal} 上传完成，后端正在解析入库。`
        : `${fileIndex}/${fileTotal} 上传完成，后端正在转换发布。`);
    startParseProgress(scope);
    const payload = await requestJson(API.uploadComplete(session.sessionId), {method: "POST"});
    stopParseProgress(scope);
    if (payload.code !== 0) {
        throw new Error(payload.message || "处理失败");
    }
    localStorage.removeItem(uploadSessionKey(scope, file));
    return payload.data;
}

async function resolveUploadSession(scope, file) {
    const key = uploadSessionKey(scope, file);
    const existingSessionId = localStorage.getItem(key);
    if (existingSessionId) {
        try {
            const payload = await requestJson(API.uploadSession(existingSessionId));
            if (payload.code === 0 && payload.data) {
                return payload.data;
            }
            localStorage.removeItem(key);
        } catch (error) {
            localStorage.removeItem(key);
        }
    }
    const payload = await requestJson(API.uploadInit, {
        method: "POST",
        headers: {"Content-Type": "application/json"},
        body: JSON.stringify({
            scope,
            fileName: file.name,
            totalSize: file.size,
            lastModified: file.lastModified || 0
        })
    });
    if (payload.code !== 0) {
        throw new Error(payload.message || "初始化上传失败");
    }
    localStorage.setItem(key, payload.data.sessionId);
    return payload.data;
}

function uploadSessionKey(scope, file) {
    return `gis-upload:${scope}:${file.name}:${file.size}:${file.lastModified || 0}`;
}

function validateUploadFiles(scope, files, batch) {
    const limits = UPLOAD_LIMITS[scope];
    const totalBytes = files.reduce((sum, file) => sum + file.size, 0);
    if (!batch && files[0].size > limits.singleBytes) {
        return `${scope === "vector" ? "二维" : "三维"}单文件最大支持 ${formatSize(limits.singleBytes)}，数据过大请分批次上传`;
    }
    if (batch && files.length > limits.batchFiles) {
        return `${scope === "vector" ? "二维" : "三维"}批量一次最多 ${limits.batchFiles} 个文件，数据过大请分批次上传`;
    }
    if (batch && totalBytes > limits.batchBytes) {
        return `${scope === "vector" ? "二维" : "三维"}批量一次最大支持 ${formatSize(limits.batchBytes)}，数据过大请分批次上传`;
    }
    return "";
}

function startParseProgress(scope) {
    stopParseProgress(scope);
    let value = 9;
    setProgress(scope, "parse", value);
    upload[scope].timer = window.setInterval(() => {
        value = Math.min(96, value + Math.max(1, Math.round((98 - value) * 0.055)));
        setProgress(scope, "parse", value);
    }, 650);
}

function stopParseProgress(scope) {
    if (upload[scope].timer) {
        window.clearInterval(upload[scope].timer);
        upload[scope].timer = null;
    }
}

function resetProgress(scope) {
    stopParseProgress(scope);
    setProgress(scope, "upload", 0);
    setProgress(scope, "parse", 0);
    setPipeline(scope, "upload");
    upload[scope].results = [];
}

function setProgress(scope, type, percent) {
    const safe = Math.max(0, Math.min(100, percent));
    if (type === "upload") {
        upload[scope].uploadPercent = safe;
    } else {
        upload[scope].parsePercent = safe;
    }
}

function setPipeline(scope, phase) {
    upload[scope].phase = phase;
}

function setUploadLog(scope, text) {
    upload[scope].log = text;
}

function firstFailedMessage(items) {
    const failed = items.find(item => String(item.status || "").startsWith("FAILED"));
    return failed ? (failed.message || failed.status || "存在处理失败文件") : "";
}

async function refreshLayers(importedItems = [], existingLayerIds = null) {
    layerLoading.value = true;
    layerError.value = "";
    try {
        const payload = await requestJson(API.layers);
        const list = payload.data || [];
        layers.value = list;
        layerIds.value = new Set(list.map(layer => layer.id).filter(Boolean));
        previewImportedLayer(list, importedItems, existingLayerIds);
    } catch (error) {
        layerError.value = error.message;
    } finally {
        layerLoading.value = false;
    }
}

async function refreshDatasets(importedItems = [], existingDatasetIds = null) {
    datasetLoading.value = true;
    datasetError.value = "";
    try {
        const payload = await requestJson(API.datasets);
        const list = payload.data || [];
        datasets.value = list;
        datasetIds.value = new Set(list.map(dataset => dataset.id).filter(Boolean));
        previewImportedDataset(list, importedItems, existingDatasetIds);
    } catch (error) {
        datasetError.value = error.message;
    } finally {
        datasetLoading.value = false;
    }
}

function previewImportedLayer(list, importedItems, existingLayerIds) {
    const successful = successItems(importedItems);
    if (successful.length === 0) {
        return;
    }
    const taskIds = new Set(successful.map(item => item.taskId).filter(Boolean));
    const layer = taskIds.size > 0
        ? list.find(item => taskIds.has(item.taskId))
        : list.find(item => existingLayerIds && !existingLayerIds.has(item.id));
    if (layer) {
        previewLayer(layer.id, layer.name || layer.id);
    }
}

function previewImportedDataset(list, importedItems, existingDatasetIds) {
    const successful = successItems(importedItems);
    const imported = successful.find(item => item.id || item.tilesetUrl);
    const added = existingDatasetIds ? list.find(item => item.id && !existingDatasetIds.has(item.id)) : null;
    const target = imported || added;
    if (!target) {
        return;
    }
    const matched = target.id ? list.find(item => item.id === target.id) : null;
    const dataset = matched || target;
    const tilesetUrl = dataset.tilesetUrl || (dataset.id ? `/api/gis/objects/3dtiles/${encodeURIComponent(dataset.id)}/tileset.json` : "");
    if (tilesetUrl) {
        previewDataset(dataset.name || dataset.id || "未命名三维数据", tilesetUrl);
    }
}

function initPreview() {
    if (!window.ol) {
        setMapLog("OpenLayers 未加载。");
        return;
    }
    mapState.vectorSource = new ol.source.Vector();
    mapState.vectorLayer = new ol.layer.Vector({
        source: mapState.vectorSource,
        style: featureStyle
    });
    mapState.map = new ol.Map({
        target: "map",
        layers: [
            new ol.layer.Tile({source: new ol.source.OSM()}),
            mapState.vectorLayer
        ],
        view: new ol.View({
            center: ol.proj.fromLonLat([105, 35]),
            zoom: 4
        })
    });
    mapState.map.on("moveend", () => {
        if (mapState.activeLayer) {
            scheduleLayerLoad();
        }
    });
    initOlCesiumPreview();
}

async function initOlCesiumPreview() {
    if (!window.Cesium) {
        setMapLog("CesiumJS 未加载，二维预览可用。");
        return;
    }
    const OLCesium = await getOlCesiumConstructor();
    if (OLCesium && window.Cesium) {
        try {
            mapState.ol3d = new OLCesium({map: mapState.map});
            mapState.ol3d.setEnabled(false);
            setMapLog("已入库图层和三维数据可直接点预览。");
        } catch (error) {
            initCesiumFallback(`OL-Cesium 初始化失败，已启用 Cesium：${error.message}`);
        }
    } else {
        initCesiumFallback("Cesium 三维预览已启用。");
    }
}

function initCesiumFallback(message) {
    if (!window.Cesium) {
        setMapLog("CesiumJS 未加载，二维预览可用。");
        return;
    }
    if (!mapState.cesiumViewer) {
        mapState.cesiumViewer = new Cesium.Viewer("cesiumMap", {
            animation: false,
            baseLayerPicker: false,
            fullscreenButton: false,
            geocoder: false,
            homeButton: false,
            infoBox: false,
            sceneModePicker: false,
            selectionIndicator: false,
            timeline: false,
            navigationHelpButton: false,
            shouldAnimate: true
        });
    }
    set3dVisible(false);
    setMapLog(message);
}

function getLoadedOlCesiumConstructor() {
    if (window.olcs && window.olcs.OLCesium) {
        return window.olcs.OLCesium;
    }
    return null;
}

async function getOlCesiumConstructor() {
    const loaded = getLoadedOlCesiumConstructor();
    if (loaded) {
        return loaded;
    }
    if (!mapState.olCesiumPromise) {
        mapState.olCesiumPromise = import(/* @vite-ignore */ OL_CESIUM_MODULE)
            .then(module => module.default || module.OLCesium || getLoadedOlCesiumConstructor())
            .catch(error => {
                setMapLog(`OL-Cesium 加载失败，启用 Cesium：${error.message}`);
                return null;
            });
    }
    return mapState.olCesiumPromise;
}

function switchPreviewMode(mode) {
    previewMode.value = mode;
    const enable3d = mode === "3d";
    if (mapState.ol3d) {
        mapState.ol3d.setEnabled(enable3d);
        set3dVisible(enable3d);
        if (enable3d) {
            setMapLog("三维视图已启用。");
        }
    } else {
        set3dVisible(enable3d);
    }
    if (!enable3d && mapState.map) {
        mapState.map.updateSize();
    }
}

function set3dVisible(visible) {
    const node = document.getElementById("cesiumMap");
    if (node) {
        node.classList.toggle("hidden", !visible);
    }
    previewMode.value = visible ? "3d" : "2d";
}

async function previewLayer(layerId, layerName) {
    if (!mapState.map || !mapState.vectorSource) {
        setMapLog("二维地图未初始化。");
        return;
    }
    mapState.activeLayer = {id: layerId, name: layerName};
    activeLayerName.value = layerName;
    mapState.fitOnNextLoad = true;
    mapState.fullExtentLoad = true;
    switchPreviewMode("2d");
    setMapLog(`加载二维图层：${layerName}`);
    await loadLayerFeatures();
}

function scheduleLayerLoad() {
    if (mapState.fullExtentLoad) {
        return;
    }
    window.clearTimeout(mapState.loadLayerTimer);
    mapState.loadLayerTimer = window.setTimeout(() => loadLayerFeatures(), 260);
}

async function loadLayerFeatures() {
    if (!mapState.activeLayer || !mapState.map) {
        return;
    }
    const extent = mapState.fullExtentLoad
        ? [-180, -90, 180, 90]
        : ol.proj.transformExtent(mapState.map.getView().calculateExtent(mapState.map.getSize()), "EPSG:3857", "EPSG:4326");
    mapState.fullExtentLoad = false;
    try {
        const payload = await requestJson(`${API.features(mapState.activeLayer.id)}?bbox=${extent.join(",")}`);
        const collection = payload.data || {type: "FeatureCollection", features: []};
        const features = new ol.format.GeoJSON().readFeatures(collection, {
            dataProjection: "EPSG:4326",
            featureProjection: "EPSG:3857"
        });
        mapState.vectorSource.clear();
        mapState.vectorSource.addFeatures(features);
        if (features.length > 0 && mapState.fitOnNextLoad) {
            mapState.map.getView().fit(mapState.vectorSource.getExtent(), {
                padding: [36, 36, 36, 36],
                maxZoom: 17,
                duration: 300
            });
            mapState.fitOnNextLoad = false;
        }
        setMapLog(`已加载 ${features.length} 个二维要素。`);
    } catch (error) {
        setMapLog(`二维图层加载失败：${error.message}`);
    }
}

async function previewDatasetFromRow(dataset) {
    const tilesetUrl = dataset.tilesetUrl || `/api/gis/objects/3dtiles/${encodeURIComponent(dataset.id)}/tileset.json`;
    await previewDataset(dataset.name || dataset.id || "未命名三维数据", tilesetUrl);
}

async function previewDataset(name, tilesetUrl) {
    if (!window.Cesium) {
        setMapLog("CesiumJS 未加载。");
        return;
    }
    activeDatasetName.value = name;
    switchPreviewMode("3d");
    if (!mapState.cesiumViewer && !mapState.ol3d) {
        initCesiumFallback("Cesium 三维预览已启用。");
    }
    setMapLog(`加载三维数据：${name}`);
    try {
        if (mapState.ol3d && !mapState.cesiumViewer) {
            mapState.cesiumViewer = mapState.ol3d.getCesiumScene
                ? {scene: mapState.ol3d.getCesiumScene()}
                : null;
        }
        await loadCesiumTileset(tilesetUrl);
        setMapLog(`三维数据已加载：${name}`);
    } catch (error) {
        setMapLog(`三维数据加载失败：${error.message}`);
    }
}

async function loadCesiumTileset(tilesetUrl) {
    const scene = mapState.cesiumViewer && mapState.cesiumViewer.scene
        ? mapState.cesiumViewer.scene
        : (mapState.ol3d && mapState.ol3d.getCesiumScene ? mapState.ol3d.getCesiumScene() : null);
    if (!scene) {
        throw new Error("Cesium 场景未初始化");
    }
    if (mapState.tileset) {
        scene.primitives.remove(mapState.tileset);
        mapState.tileset = null;
    }
    const tileset = await Cesium.Cesium3DTileset.fromUrl(tilesetUrl);
    scene.primitives.add(tileset);
    mapState.tileset = tileset;
    const viewer = mapState.cesiumViewer && mapState.cesiumViewer.flyTo ? mapState.cesiumViewer : null;
    if (viewer) {
        await viewer.flyTo(tileset);
    } else if (scene.camera) {
        scene.camera.flyToBoundingSphere(tileset.boundingSphere, {
            duration: 0.8
        });
    }
}

function featureStyle(feature) {
    const geometry = feature.getGeometry();
    const type = geometry ? geometry.getType() : "";
    const stroke = new ol.style.Stroke({color: "#1f6fd6", width: 2});
    const fill = new ol.style.Fill({color: "rgba(31, 111, 214, 0.22)"});
    const image = new ol.style.Circle({
        radius: 5,
        fill: new ol.style.Fill({color: "#1f9bb8"}),
        stroke: new ol.style.Stroke({color: "#ffffff", width: 2})
    });
    if (type.includes("Point")) {
        return new ol.style.Style({image});
    }
    return new ol.style.Style({stroke, fill, image});
}

function setMapLog(text) {
    mapLog.value = text;
}
</script>
