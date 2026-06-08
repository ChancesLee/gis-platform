export const UPLOAD_LIMITS = {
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
