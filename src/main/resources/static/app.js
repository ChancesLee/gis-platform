const API = {
    vectorSingle: "/api/gis/vector/import",
    vectorBatch: "/api/gis/vector/import-batch",
    datasetSingle: "/api/gis/3d-datasets/import",
    datasetBatch: "/api/gis/3d-datasets/import-batch",
    layers: "/api/gis/layers",
    datasets: "/api/gis/3d-datasets"
};

const state = {
    vectorMode: "single",
    datasetMode: "single",
    vectorTimer: null,
    datasetTimer: null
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
    document.getElementById("refreshLayers").addEventListener("click", refreshLayers);
    document.getElementById("refreshDatasets").addEventListener("click", refreshDatasets);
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
    const data = new FormData();
    data.append(fieldName, file);
    submit(url, data, scope);
}

function uploadBatch(inputId, url, fieldName, scope) {
    const input = document.getElementById(inputId);
    const files = Array.from(input.files || []);
    if (files.length === 0) {
        setLog(scope, "先选择批量文件。");
        return;
    }
    const data = new FormData();
    files.forEach(file => data.append(fieldName, file));
    submit(url, data, scope);
}

function submit(url, data, scope) {
    const xhr = new XMLHttpRequest();
    resetProgress(scope);
    setBusy(scope, true);
    setPipeline(scope, "upload");
    setLog(scope, "已建立上传请求。");

    xhr.upload.onprogress = event => {
        if (!event.lengthComputable) {
            return;
        }
        const percent = Math.round((event.loaded / event.total) * 100);
        setProgress(scope, "upload", percent);
        if (percent >= 100) {
            setPipeline(scope, "parse");
            setLog(scope, scope === "vector"
                ? "上传完成，后端正在调用 GDAL 识别图层、转换 GeoJSONSeq、写入 PostGIS。"
                : "上传完成，后端正在识别 zip 类型、转换 OSGB 或发布 3D Tiles。");
            startParseProgress(scope);
        }
    };

    xhr.onload = () => {
        stopParseProgress(scope);
        setBusy(scope, false);
        setProgress(scope, "upload", 100);
        setProgress(scope, "parse", 100);
        setPipeline(scope, "done");

        const payload = parseJson(xhr.responseText);
        if (xhr.status < 200 || xhr.status >= 300 || !payload) {
            setLog(scope, `请求失败：HTTP ${xhr.status}`);
            renderResults(scope, []);
            return;
        }
        if (payload.code !== 0) {
            setLog(scope, `处理失败：${payload.message || "未知错误"}`);
            renderResults(scope, []);
            return;
        }
        const items = Array.isArray(payload.data) ? payload.data : [payload.data];
        const validItems = items.filter(Boolean);
        renderResults(scope, validItems);
        const failedMessage = firstFailedMessage(validItems);
        setLog(scope, failedMessage || `处理完成，返回 ${items.length} 条结果。`);
        if (scope === "vector") {
            refreshLayers();
        } else {
            refreshDatasets();
        }
    };

    xhr.onerror = () => {
        stopParseProgress(scope);
        setBusy(scope, false);
        setPipeline(scope, "done");
        setLog(scope, "网络请求失败。");
    };

    xhr.open("POST", url);
    xhr.send(data);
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
        <div class="link-row">
            <a href="${API.layers}" target="_blank" rel="noreferrer">图层列表 JSON</a>${renderHelpTip("打开二维图层列表接口，返回已发布图层的 JSON。用于复制 layerId、确认要素数量。")}
            <a href="/api/gis/layers/{layerId}/features?bbox=116,39,117,40" target="_blank" rel="noreferrer">bbox 查询模板</a>${renderHelpTip("按范围查询图层要素。把 {layerId} 换成真实图层 ID，bbox 格式为 minx,miny,maxx,maxy，经纬度顺序。")}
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
            ${proxyUrl ? `<a href="${escapeAttribute(proxyUrl)}" target="_blank" rel="noreferrer">打开 API 代理</a>${renderHelpTip("通过后端 API 代理读取 MinIO 中的 tileset.json。Cesium 或浏览器都可以用这个地址访问三维瓦片入口。")}` : ""}
            ${tilesetUrl ? `<a href="${escapeAttribute(tilesetUrl)}" target="_blank" rel="noreferrer">打开 tilesetUrl</a>${renderHelpTip("打开接口返回的 tilesetUrl。它是三维数据集入口地址，可给 Cesium 加载 3D Tiles。")}` : ""}
        </div>
    `;
    return node;
}

async function refreshLayers() {
    const target = document.getElementById("layerList");
    target.innerHTML = `<div class="table-empty">加载图层...</div>`;
    try {
        const payload = await requestJson(API.layers);
        const layers = payload.data || [];
        document.getElementById("layerCount").textContent = layers.length;
        if (layers.length === 0) {
            target.innerHTML = `<div class="table-empty">暂无图层。</div>`;
            return;
        }
        target.innerHTML = "";
        layers.forEach(layer => target.appendChild(renderLayerRow(layer)));
    } catch (error) {
        target.innerHTML = `<div class="table-empty">图层加载失败：${escapeHtml(error.message)}</div>`;
    }
}

async function refreshDatasets() {
    const target = document.getElementById("datasetList");
    target.innerHTML = `<div class="table-empty">加载三维数据集...</div>`;
    try {
        const payload = await requestJson(API.datasets);
        const datasets = payload.data || [];
        document.getElementById("datasetCount").textContent = datasets.length;
        if (datasets.length === 0) {
            target.innerHTML = `<div class="table-empty">暂无三维数据集。</div>`;
            return;
        }
        target.innerHTML = "";
        datasets.forEach(dataset => target.appendChild(renderDatasetRow(dataset)));
    } catch (error) {
        target.innerHTML = `<div class="table-empty">三维数据集加载失败：${escapeHtml(error.message)}</div>`;
    }
}

function renderLayerRow(layer) {
    const node = document.createElement("section");
    node.className = "table-row";
    const bboxUrl = `/api/gis/layers/${encodeURIComponent(layer.id)}/features?bbox=116,39,117,40`;
    node.innerHTML = `
        <div class="table-title">
            <strong>${escapeHtml(layer.name || layer.id)}</strong>
            <span>layerId: ${escapeHtml(layer.id)} / features: ${escapeHtml(layer.featureCount ?? 0)}</span>
        </div>
        <div class="link-row">
            <a href="${escapeAttribute(bboxUrl)}" target="_blank" rel="noreferrer">bbox 模板</a>
        </div>
    `;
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
            ${proxyUrl ? `<a href="${escapeAttribute(proxyUrl)}" target="_blank" rel="noreferrer">代理</a>` : ""}
        </div>
    `;
    return node;
}

async function requestJson(url) {
    const response = await fetch(url);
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

function renderHelpTip(text) {
    const safeText = escapeAttribute(text);
    return `<span class="help-tip" tabindex="0" role="img" aria-label="${safeText}" data-tip="${safeText}">?</span>`;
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
