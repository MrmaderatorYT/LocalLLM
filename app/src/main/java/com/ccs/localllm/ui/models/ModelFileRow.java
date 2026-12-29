package com.ccs.localllm.ui.models;

import com.ccs.localllm.model.DownloadProgress;
import com.ccs.localllm.model.ModelFile;

/** A weight file together with its local state, ready to be shown in a list row. */
final class ModelFileRow {

    enum Status {
        AVAILABLE,
        DOWNLOADING,
        INSTALLED,

        /** Downloaded by a version that knew nothing of projectors; only that part is missing. */
        PROJECTOR_MISSING
    }

    private final ModelFile file;
    private final ModelFile projector;
    private final String localFileName;
    private final Status status;
    private final DownloadProgress progress;
    private final boolean fitsDevice;

    ModelFileRow(ModelFile file, ModelFile projector, String localFileName, Status status,
                 DownloadProgress progress, boolean fitsDevice) {
        this.file = file;
        this.projector = projector;
        this.localFileName = localFileName;
        this.status = status;
        this.progress = progress;
        this.fitsDevice = fitsDevice;
    }

    ModelFile file() {
        return file;
    }

    /** Comes along with the weights; {@code null} for a text-only model. */
    ModelFile projector() {
        return projector;
    }

    long totalSizeBytes() {
        return file.sizeBytes() + (projector == null ? 0 : projector.sizeBytes());
    }

    String localFileName() {
        return localFileName;
    }

    Status status() {
        return status;
    }

    /** Latest progress while {@link Status#DOWNLOADING}, otherwise {@code null}. */
    DownloadProgress progress() {
        return progress;
    }

    /** Whether this device has the memory and the disk space for these weights. */
    boolean fitsDevice() {
        return fitsDevice;
    }
}
