export const API = {
    uploadInit: "/api/gis/uploads/init",
    uploadSession: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}`,
    uploadChunk: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}/chunks`,
    uploadComplete: sessionId => `/api/gis/uploads/${encodeURIComponent(sessionId)}/complete`,
    layers: "/api/gis/layers",
    datasets: "/api/gis/3d-datasets",
    features: layerId => `/api/gis/layers/${encodeURIComponent(layerId)}/features`
};

export async function requestJson(url, options = {}) {
    const response = await fetch(url, options);
    const text = await response.text();
    if (!response.ok) {
        throw new Error(text || `HTTP ${response.status}`);
    }
    if (!text) {
        return {};
    }
    try {
        return JSON.parse(text);
    } catch (error) {
        throw new Error("响应不是合法 JSON");
    }
}
