const API = {
    vectorSingle: "/api/gis/vector/import",
    vectorBatch: "/api/gis/vector/import-batch",
    datasetSingle: "/api/gis/3d-datasets/import",
    datasetBatch: "/api/gis/3d-datasets/import-batch",
    uploadInit: "/api/gis/uploads/init",
    uploadSession: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}`,
    uploadChunk: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}/chunks`,
    uploadComplete: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}/complete`,
    layers: "/api/gis/layers",
    datasets: "/api/gis/3d-datasets",
    features: layerId => `/api/gis/layers/${encodeURIComponent(layerId)}/features`
};

const UPLOAD_LIMITS = {
    vector: {
        singleBytes: 2 * 1024 * 1024 * 1024,
        batchBytes: 4 * 1024 * 1024 * 1024,
        batchFiles: 20
    },
    dataset: {
        singleBytes: 8 * 1024 * 1024 * 1024,
        batchBytes: 16 * 1024 * 1024 * 1024,
        batchFiles: 10
    }
};

const OL_CESIUM_MODULE = "/vendor/olcs/2.22.1/lib/olcs.js";

const state = {
    vectorMode: "single",
    datasetMode: "single",
    vectorTimer: null,
    datasetTimer: null,
    map: null,
    vectorSource: null,
    vectorLayer: null,
    ol3d: null,
    olCesiumPromise: null,
    cesiumViewer: null,
    activeLayer: null,
    tileset: null,
    loadLayerTimer: null,
    fitOnNextLoad: false,
    fullExtentLoad: false,
    layerIds: new Set(),
    datasetIds: new Set()
};

init();

function init() {
    bindModes();
    bindFileInput("vectorFile", "vectorFileName");
    bindFileInput("vectorFiles", "vectorFilesName");
    bindFileInput("datasetFile", "datasetFileName");
    bindFileInput("datasetFiles", "datasetFilesName");
    bindDropzone("vectorSingleDrop", "vectorFile");
    bindDropzone("vectorBatchDrop", "vectorFiles");
    bindDropzone("datasetSingleDrop", "datasetFile");
    bindDropzone("datasetBatchDrop", "datasetFiles");
    bindUploads();
    bindRefresh();
    bindTechStack();
    bindArchitecture();
    initPreview();
    refreshLayers();
    refreshDatasets();
}

function bindModes() {
    document.querySelectorAll(".mode").forEach(button => {
        button.addEventListener("click", () => {
            const scope = button.dataset.scope;
            const mode = button.dataset.mode;
            state[`${scope}Mode`] = mode;
            document.querySelectorAll(`.mode[data-scope="${scope}"]`).forEach(item => {
                item.classList.toggle("active", item === button);
            });
            document.getElementById(`${scope}SingleDrop`).classList.toggle("active", mode === "single");
            document.getElementById(`${scope}BatchDrop`).classList.toggle("active", mode === "batch");
        });
    });
}

function bindFileInput(inputId, labelId) {
    const input = document.getElementById(inputId);
    input.addEventListener("change", () => {
        updateFileLabel(inputId, labelId);
    });
}

function bindDropzone(zoneId, inputId) {
    const zone = document.getElementById(zoneId);
    const input = document.getElementById(inputId);
    ["dragenter", "dragover"].forEach(type => {
        zone.addEventListener(type, event => {
            event.preventDefault();
            zone.classList.add("dragging");
        });
    });
    ["dragleave", "drop"].forEach(type => {
        zone.addEventListener(type, event => {
            event.preventDefault();
            zone.classList.remove("dragging");
        });
    });
    zone.addEventListener("drop", event => {
        input.files = event.dataTransfer.files;
        updateFileLabel(inputId, inputId + "Name");
    });
}

function bindUploads() {
    document.getElementById("vectorUpload").addEventListener("click", () => {
        if (state.vectorMode === "single") {
            uploadSingle("vectorFile", API.vectorSingle, "file", "vector");
        } else {
            uploadBatch("vectorFiles", API.vectorBatch, "files", "vector");
        }
    });
    document.getElementById("datasetUpload").addEventListener("click", () => {
        if (state.datasetMode === "single") {
            uploadSingle("datasetFile", API.datasetSingle, "file", "dataset");
        } else {
            uploadBatch("datasetFiles", API.datasetBatch, "files", "dataset");
        }
    });
}

function bindRefresh() {
    document.getElementById("refreshLayers").addEventListener("click", () => refreshLayers());
    document.getElementById("refreshDatasets").addEventListener("click", () => refreshDatasets());
}

function bindTechStack() {
    bindTogglePanel("techStackToggle", "techStackPanel");
}

function bindArchitecture() {
    bindTogglePanel("architectureToggle", "architecturePanel");
}

function bindTogglePanel(buttonId, panelId) {
    const button = document.getElementById(buttonId);
    const panel = document.getElementById(panelId);
    if (!button || !panel) {
        return;
    }
    button.addEventListener("click", () => {
        const visible = panel.classList.toggle("hidden") === false;
        button.classList.toggle("active", visible);
        button.setAttribute("aria-expanded", String(visible));
    });
}

function updateFileLabel(inputId, labelId) {
    const input = document.getElementById(inputId);
    const label = document.getElementById(labelId);
    const files = Array.from(input.files || []);
    label.textContent = files.length === 0 ? "未选择文件" : files.map(file => `${file.name} (${formatSize(file.size)})`).join(" / ");
}

function uploadSingle(inputId, url, fieldName, scope) {
    const input = document.getElementById(inputId);
    const file = input.files && input.files[0];
    if (!file) {
        setLog(scope, "先选择文件。");
        return;
    }
    submitResumableFiles([file], scope, false);
}

function uploadBatch(inputId, url, fieldName, scope) {
    const input = document.getElementById(inputId);
    const files = Array.from(input.files || []);
    if (files.length === 0) {
        setLog(scope, "先选择批量文件。");
        return;
    }
    submitResumableFiles(files, scope, true);
}

async function submitResumableFiles(files, scope, batch) {
    const existingLayerIds = new Set(state.layerIds);
    const existingDatasetIds = new Set(state.datasetIds);
    const validationMessage = validateUploadFiles(scope, files, batch);
    if (validationMessage) {
        setLog(scope, validationMessage);
        renderResults(scope, []);
        return;
    }
    resetProgress(scope);
    setBusy(scope, true);
    setPipeline(scope, "upload");
    setLog(scope, "已建立断点续传会话。");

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
        renderResults(scope, validItems);
        const failedMessage = firstFailedMessage(validItems);
        setLog(scope, failedMessage || `处理完成，返回 ${validItems.length} 条结果。`);
        if (scope === "vector") {
            refreshLayers(validItems, existingLayerIds);
        } else {
            refreshDatasets(validItems, existingDatasetIds);
        }
    } catch (error) {
        stopParseProgress(scope);
        setPipeline(scope, "done");
        setLog(scope, `${error.message}。同文件重新点击可继续上传。`);
        renderResults(scope, results.filter(Boolean));
    } finally {
        setBusy(scope, false);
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
    setLog(scope, `${fileIndex}/${fileTotal} 上传 ${file.name}，已存在 ${uploadedChunks.size}/${session.totalChunks} 个分片。`);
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
    setLog(scope, scope === "vector"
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
    state[`${scope}Timer`] = window.setInterval(() => {
        value = Math.min(96, value + Math.max(1, Math.round((98 - value) * 0.055)));
        setProgress(scope, "parse", value);
    }, 650);
}

function stopParseProgress(scope) {
    const key = `${scope}Timer`;
    if (state[key]) {
        window.clearInterval(state[key]);
        state[key] = null;
    }
}

function resetProgress(scope) {
    stopParseProgress(scope);
    setProgress(scope, "upload", 0);
    setProgress(scope, "parse", 0);
    setPipeline(scope, "upload");
    renderResults(scope, []);
}

function setProgress(scope, type, percent) {
    const safe = Math.max(0, Math.min(100, percent));
    const idPrefix = scope === "vector" ? "vector" : "dataset";
    const name = type === "upload" ? "Upload" : "Parse";
    document.getElementById(`${idPrefix}${name}Percent`).textContent = `${safe}%`;
    document.getElementById(`${idPrefix}${name}Bar`).style.width = `${safe}%`;
}

function setPipeline(scope, phase) {
    ["Upload", "Parse", "Done"].forEach(name => {
        const node = document.getElementById(`${scope}Step${name}`);
        node.classList.remove("active", "done");
    });
    const upload = document.getElementById(`${scope}StepUpload`);
    const parse = document.getElementById(`${scope}StepParse`);
    const done = document.getElementById(`${scope}StepDone`);
    if (phase === "upload") {
        upload.classList.add("active");
    }
    if (phase === "parse") {
        upload.classList.add("done");
        parse.classList.add("active");
    }
    if (phase === "done") {
        upload.classList.add("done");
        parse.classList.add("done");
        done.classList.add("done");
    }
}

function setLog(scope, text) {
    document.getElementById(`${scope}Log`).textContent = text;
}

function setBusy(scope, busy) {
    document.getElementById(`${scope}Upload`).disabled = busy;
}

function renderResults(scope, items) {
    const target = document.getElementById(`${scope}Results`);
    target.innerHTML = "";
    items.forEach(item => {
        target.appendChild(scope === "dataset" ? renderDatasetResult(item) : renderVectorResult(item));
    });
}

function renderVectorResult(item) {
    const failed = String(item.status || "").startsWith("FAILED");
    const node = document.createElement("section");
    node.className = `result-card${failed ? " failed" : ""}`;
    node.innerHTML = `
        <h3>${escapeHtml(item.status || "UNKNOWN")}</h3>
        <div class="kv-grid">
            <b>taskId</b><span>${escapeHtml(item.taskId || "-")}</span>
            <b>message</b><span>${escapeHtml(item.message || "-")}</span>
        </div>
    `;
    return node;
}

function renderDatasetResult(item) {
    const failed = String(item.status || "").startsWith("FAILED");
    const proxyUrl = item.id ? `/api/gis/objects/3dtiles/${encodeURIComponent(item.id)}/tileset.json` : "";
    const tilesetUrl = item.tilesetUrl || proxyUrl;
    const node = document.createElement("section");
    node.className = `result-card${failed ? " failed" : ""}`;
    node.innerHTML = `
        <h3>${escapeHtml(item.name || "未命名三维数据")}</h3>
        <div class="kv-grid">
            <b>datasetId</b><span>${escapeHtml(item.id || "-")}</span>
            <b>类型</b><span>${escapeHtml(item.dataType || "-")}</span>
            <b>状态</b><span>${escapeHtml(item.status || "-")}</span>
            <b>代理地址</b><span>${escapeHtml(proxyUrl || "-")}</span>
            <b>返回地址</b><span>${escapeHtml(tilesetUrl || "-")}</span>
        </div>
        <div class="link-row">
            ${tilesetUrl ? `<button type="button" data-preview-dataset="${escapeAttribute(item.id || "")}" data-preview-name="${escapeAttribute(item.name || item.id || "未命名三维数据")}" data-preview-url="${escapeAttribute(tilesetUrl)}">预览三维</button>` : ""}
        </div>
    `;
    bindDatasetPreviewButtons(node);
    return node;
}

async function refreshLayers(importedItems = [], existingLayerIds = null) {
    const target = document.getElementById("layerList");
    target.innerHTML = `<div class="table-empty">加载图层...</div>`;
    try {
        const payload = await requestJson(API.layers);
        const layers = payload.data || [];
        document.getElementById("layerCount").textContent = layers.length;
        state.layerIds = new Set(layers.map(layer => layer.id).filter(Boolean));
        if (layers.length === 0) {
            target.innerHTML = `<div class="table-empty">暂无图层。</div>`;
            return;
        }
        target.innerHTML = "";
        layers.forEach(layer => target.appendChild(renderLayerRow(layer)));
        previewImportedLayer(layers, importedItems, existingLayerIds);
    } catch (error) {
        target.innerHTML = `<div class="table-empty">图层加载失败：${escapeHtml(error.message)}</div>`;
    }
}

async function refreshDatasets(importedItems = [], existingDatasetIds = null) {
    const target = document.getElementById("datasetList");
    target.innerHTML = `<div class="table-empty">加载三维数据集...</div>`;
    try {
        const payload = await requestJson(API.datasets);
        const datasets = payload.data || [];
        document.getElementById("datasetCount").textContent = datasets.length;
        state.datasetIds = new Set(datasets.map(dataset => dataset.id).filter(Boolean));
        if (datasets.length === 0) {
            target.innerHTML = `<div class="table-empty">暂无三维数据集。</div>`;
            return;
        }
        target.innerHTML = "";
        datasets.forEach(dataset => target.appendChild(renderDatasetRow(dataset)));
        previewImportedDataset(datasets, importedItems, existingDatasetIds);
    } catch (error) {
        target.innerHTML = `<div class="table-empty">三维数据集加载失败：${escapeHtml(error.message)}</div>`;
    }
}

function previewImportedLayer(layers, importedItems, existingLayerIds) {
    const successful = successItems(importedItems);
    if (successful.length === 0) {
        return;
    }
    const taskIds = new Set(successful
        .map(item => item.taskId)
        .filter(Boolean));
    const layer = taskIds.size > 0
        ? layers.find(item => taskIds.has(item.taskId))
        : layers.find(item => existingLayerIds && !existingLayerIds.has(item.id));
    if (layer) {
        previewLayer(layer.id, layer.name || layer.id);
    }
}

function previewImportedDataset(datasets, importedItems, existingDatasetIds) {
    const successful = successItems(importedItems);
    const imported = successful.find(item => item.id || item.tilesetUrl);
    const added = existingDatasetIds ? datasets.find(item => item.id && !existingDatasetIds.has(item.id)) : null;
    const target = imported || added;
    if (!target) {
        return;
    }
    const matched = target.id ? datasets.find(item => item.id === target.id) : null;
    const dataset = matched || target;
    const tilesetUrl = dataset.tilesetUrl || (dataset.id ? `/api/gis/objects/3dtiles/${encodeURIComponent(dataset.id)}/tileset.json` : "");
    if (tilesetUrl) {
        previewDataset(dataset.name || dataset.id || "未命名三维数据", tilesetUrl);
    }
}

function successItems(items) {
    return (Array.isArray(items) ? items : [])
        .filter(item => item && !String(item.status || "").startsWith("FAILED"));
}

function renderLayerRow(layer) {
    const node = document.createElement("section");
    node.className = "table-row";
    node.innerHTML = `
        <div class="table-title">
            <strong>${escapeHtml(layer.name || layer.id)}</strong>
            <span>layerId: ${escapeHtml(layer.id)} / ${escapeHtml(layer.geomType || "-")} / features: ${escapeHtml(layer.featureCount ?? 0)}</span>
        </div>
        <div class="link-row">
            <button type="button" data-preview-layer="${escapeAttribute(layer.id)}" data-preview-name="${escapeAttribute(layer.name || layer.id)}">预览</button>
        </div>
    `;
    bindLayerPreviewButtons(node);
    return node;
}

function renderDatasetRow(dataset) {
    const failed = String(dataset.status || "").startsWith("FAILED");
    const proxyUrl = dataset.id ? `/api/gis/objects/3dtiles/${encodeURIComponent(dataset.id)}/tileset.json` : "";
    const node = document.createElement("section");
    node.className = "table-row";
    node.innerHTML = `
        <div class="table-title">
            <strong>${escapeHtml(dataset.name || dataset.id)}</strong>
            <span>datasetId: ${escapeHtml(dataset.id)} / ${escapeHtml(dataset.dataType || "-")}</span>
        </div>
        <div class="link-row">
            <span class="mini-badge${failed ? " failed" : ""}">${escapeHtml(dataset.status || "-")}</span>
            ${proxyUrl && !failed ? `<button type="button" data-preview-dataset="${escapeAttribute(dataset.id)}" data-preview-name="${escapeAttribute(dataset.name || dataset.id)}" data-preview-url="${escapeAttribute(proxyUrl)}">预览</button>` : ""}
        </div>
    `;
    bindDatasetPreviewButtons(node);
    return node;
}

function initPreview() {
    if (!window.ol) {
        setMapLog("OpenLayers 未加载。");
        return;
    }
    state.vectorSource = new ol.source.Vector();
    state.vectorLayer = new ol.layer.Vector({
        source: state.vectorSource,
        style: featureStyle
    });
    state.map = new ol.Map({
        target: "map",
        layers: [
            new ol.layer.Tile({
                source: new ol.source.OSM()
            }),
            state.vectorLayer
        ],
        view: new ol.View({
            center: ol.proj.fromLonLat([105, 35]),
            zoom: 4
        })
    });
    state.map.on("moveend", () => {
        if (state.activeLayer) {
            scheduleLayerLoad();
        }
    });
    document.getElementById("view2d").addEventListener("click", () => switchPreviewMode(false));
    document.getElementById("view3d").addEventListener("click", () => switchPreviewMode(true));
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
            state.ol3d = new OLCesium({map: state.map});
            state.ol3d.setEnabled(false);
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
    if (!state.cesiumViewer) {
        state.cesiumViewer = new Cesium.Viewer("cesiumMap", {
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
    if (window.OLCesium) {
        return window.OLCesium;
    }
    return null;
}

async function getOlCesiumConstructor() {
    const loaded = getLoadedOlCesiumConstructor();
    if (loaded) {
        return loaded;
    }
    if (!state.olCesiumPromise) {
        state.olCesiumPromise = import(OL_CESIUM_MODULE)
            .then(module => {
                const OLCesium = module.default || module.OLCesium;
                if (OLCesium) {
                    window.OLCesium = OLCesium;
                    window.olcs = Object.assign({}, module, {OLCesium});
                }
                return OLCesium || null;
            })
            .catch(error => {
                state.olCesiumPromise = null;
                throw error;
            });
    }
    try {
        return await state.olCesiumPromise;
    } catch (error) {
        initCesiumFallback(`OL-Cesium 加载失败，已启用 Cesium：${error.message}`);
        return null;
    }
}

function getCesiumScene() {
    if (!state.ol3d) {
        return state.cesiumViewer ? state.cesiumViewer.scene : null;
    }
    if (state.ol3d.getCesiumScene) {
        return state.ol3d.getCesiumScene();
    }
    const cesium = state.ol3d.getCesium && state.ol3d.getCesium();
    return cesium && cesium.scene ? cesium.scene : null;
}

function set3dEnabled(enabled) {
    if (state.ol3d) {
        state.ol3d.setEnabled(enabled);
        set3dVisible(false);
        return true;
    }
    if (state.cesiumViewer) {
        set3dVisible(enabled);
        if (enabled) {
            syncCesiumToMap();
        }
        return true;
    }
    return false;
}

async function ensure3dReady() {
    if ((state.ol3d || state.cesiumViewer) && window.Cesium) {
        return true;
    }
    if (!window.Cesium) {
        setMapLog("CesiumJS 未加载。");
        return false;
    }
    const OLCesium = await getOlCesiumConstructor();
    if (!OLCesium) {
        initCesiumFallback("Cesium 三维预览已启用。");
        return Boolean(state.cesiumViewer);
    }
    try {
        state.ol3d = new OLCesium({map: state.map});
        state.ol3d.setEnabled(false);
        return true;
    } catch (error) {
        initCesiumFallback(`OL-Cesium 初始化失败，已启用 Cesium：${error.message}`);
        return Boolean(state.cesiumViewer);
    }
}

function set3dVisible(visible) {
    document.getElementById("map").classList.toggle("hidden", visible);
    document.getElementById("cesiumMap").classList.toggle("hidden", !visible);
    if (!visible && state.map) {
        state.map.updateSize();
    }
    if (visible && state.cesiumViewer) {
        state.cesiumViewer.resize();
    }
}

function syncCesiumToMap() {
    if (!state.cesiumViewer || !state.map) {
        return;
    }
    const center = ol.proj.toLonLat(state.map.getView().getCenter());
    const height = Math.max(1200, 20000000 / Math.max(1, Math.pow(2, state.map.getView().getZoom())));
    state.cesiumViewer.camera.flyTo({
        destination: Cesium.Cartesian3.fromDegrees(center[0], center[1], height),
        duration: 0.35
    });
}

function bindLayerPreviewButtons(root) {
    root.querySelectorAll("[data-preview-layer]").forEach(button => {
        button.addEventListener("click", () => {
            previewLayer(button.dataset.previewLayer, button.dataset.previewName);
        });
    });
}

function bindDatasetPreviewButtons(root) {
    root.querySelectorAll("[data-preview-dataset]").forEach(button => {
        button.addEventListener("click", () => {
            previewDataset(button.dataset.previewName, button.dataset.previewUrl);
        });
    });
}

function previewLayer(layerId, layerName) {
    if (!state.map || !state.vectorSource) {
        setMapLog("地图未初始化。");
        return;
    }
    switchPreviewMode(false);
    state.activeLayer = {id: layerId, name: layerName};
    state.fitOnNextLoad = true;
    state.fullExtentLoad = true;
    document.getElementById("activeLayerName").textContent = layerName || layerId;
    setMapLog("加载二维图层...");
    loadActiveLayer();
}

async function loadActiveLayer() {
    const layer = state.activeLayer;
    if (!layer || !state.map) {
        return;
    }
    const extent4326 = state.fullExtentLoad
        ? [-180, -90, 180, 90]
        : ol.proj.transformExtent(state.map.getView().calculateExtent(state.map.getSize()), "EPSG:3857", "EPSG:4326");
    state.fullExtentLoad = false;
    const bbox = extent4326.map(value => Number(value.toFixed(7))).join(",");
    try {
        const response = await fetch(`${API.features(layer.id)}?bbox=${encodeURIComponent(bbox)}`);
        if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
        }
        const geojson = await response.json();
        const features = new ol.format.GeoJSON().readFeatures(geojson, {
            dataProjection: "EPSG:4326",
            featureProjection: "EPSG:3857"
        });
        state.vectorSource.clear();
        state.vectorSource.addFeatures(features);
        setMapLog(`二维图层已渲染：${features.length} 个要素。`);
        if (features.length > 0 && state.fitOnNextLoad) {
            state.fitOnNextLoad = false;
            fitFeatureExtent(features);
        }
    } catch (error) {
        setMapLog(`二维图层加载失败：${error.message}`);
    }
}

function scheduleLayerLoad() {
    window.clearTimeout(state.loadLayerTimer);
    state.loadLayerTimer = window.setTimeout(loadActiveLayer, 240);
}

function fitFeatureExtent(features) {
    const extent = ol.extent.createEmpty();
    features.forEach(feature => ol.extent.extend(extent, feature.getGeometry().getExtent()));
    if (!ol.extent.isEmpty(extent)) {
        state.map.getView().fit(extent, {
            padding: [48, 48, 48, 48],
            maxZoom: 16,
            duration: 240
        });
    }
}

async function previewDataset(datasetName, tilesetUrl) {
    if (!await ensure3dReady()) {
        return;
    }
    document.getElementById("activeDatasetName").textContent = datasetName || "未命名三维数据";
    await switchPreviewMode(true);
    setMapLog("加载三维瓦片...");
    const scene = getCesiumScene();
    if (!scene) {
        setMapLog("Cesium 场景未创建。");
        return;
    }
    if (state.tileset) {
        scene.primitives.remove(state.tileset);
        state.tileset = null;
    }
    try {
        state.tileset = await createTileset(tilesetUrl);
        scene.primitives.add(state.tileset);
        await zoomToTileset(scene, state.tileset);
        setMapLog("三维数据已渲染。");
    } catch (error) {
        setMapLog(`三维数据加载失败：${error.message}`);
    }
}

async function createTileset(url) {
    if (Cesium.Cesium3DTileset.fromUrl) {
        return Cesium.Cesium3DTileset.fromUrl(url);
    }
    return new Cesium.Cesium3DTileset({url});
}

async function zoomToTileset(scene, tileset) {
    if (tileset.readyPromise) {
        await tileset.readyPromise;
    }
    if (tileset.boundingSphere) {
        scene.camera.flyToBoundingSphere(tileset.boundingSphere, {duration: 0.8});
    }
    return null;
}

async function switchPreviewMode(enable3d) {
    if (enable3d && !await ensure3dReady()) {
        return false;
    }
    set3dEnabled(enable3d);
    document.getElementById("view2d").classList.toggle("active", !enable3d);
    document.getElementById("view3d").classList.toggle("active", enable3d);
    setMapLog(enable3d ? "三维视图已开启。" : "二维视图已开启。");
    return true;
}

function featureStyle(feature) {
    const type = feature.getGeometry().getType();
    if (type === "Point" || type === "MultiPoint") {
        return new ol.style.Style({
            image: new ol.style.Circle({
                radius: 6,
                fill: new ol.style.Fill({color: "rgba(31, 111, 214, 0.9)"}),
                stroke: new ol.style.Stroke({color: "#ffffff", width: 2})
            })
        });
    }
    if (type === "LineString" || type === "MultiLineString") {
        return new ol.style.Style({
            stroke: new ol.style.Stroke({color: "#1f6fd6", width: 3})
        });
    }
    return new ol.style.Style({
        stroke: new ol.style.Stroke({color: "#1f6fd6", width: 2}),
        fill: new ol.style.Fill({color: "rgba(31, 155, 184, 0.22)"})
    });
}

function setMapLog(text) {
    const node = document.getElementById("mapLog");
    if (node) {
        node.textContent = text;
    }
}

async function requestJson(url, options = {}) {
    const response = await fetch(url, options);
    if (!response.ok) {
        throw new Error(`HTTP ${response.status}`);
    }
    const payload = await response.json();
    if (payload.code !== 0) {
        throw new Error(payload.message || "接口失败");
    }
    return payload;
}

function parseJson(text) {
    try {
        return JSON.parse(text);
    } catch (error) {
        return null;
    }
}

function formatSize(size) {
    if (size >= 1024 * 1024 * 1024) {
        return `${(size / 1024 / 1024 / 1024).toFixed(2)}GB`;
    }
    if (size >= 1024 * 1024) {
        return `${(size / 1024 / 1024).toFixed(1)}MB`;
    }
    if (size >= 1024) {
        return `${(size / 1024).toFixed(1)}KB`;
    }
    return `${size}B`;
}

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll("\"", "&quot;")
        .replaceAll("'", "&#039;");
}

function escapeAttribute(value) {
    return escapeHtml(value).replaceAll("`", "&#096;");
}

function firstFailedMessage(items) {
    const failed = items.find(item => String(item.status || "").startsWith("FAILED"));
    if (!failed) {
        return "";
    }
    return String(failed.status || "").includes("不可重复导入")
        ? "不可重复导入"
        : (failed.message || failed.status || "处理失败");
}
