export function formatSize(bytes) {
    if (!Number.isFinite(bytes)) {
        return "-";
    }
    if (bytes < 1024) {
        return `${bytes} B`;
    }
    const units = ["KB", "MB", "GB", "TB"];
    let value = bytes / 1024;
    let index = 0;
    while (value >= 1024 && index < units.length - 1) {
        value /= 1024;
        index++;
    }
    return `${value >= 10 ? value.toFixed(1) : value.toFixed(2)} ${units[index]}`;
}

export function successItems(items) {
    return (Array.isArray(items) ? items : [])
        .filter(item => item && !String(item.status || "").startsWith("FAILED"));
}
