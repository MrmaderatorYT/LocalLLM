package com.ccs.localllm.ui.models;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.data.catalog.ModelCatalog;
import com.ccs.localllm.data.download.DownloadRequest;
import com.ccs.localllm.data.device.DeviceProfiler;
import com.ccs.localllm.data.download.ModelDownloadManager;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.model.DeviceFitPolicy;
import com.ccs.localllm.model.DownloadProgress;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.ModelFile;
import com.ccs.localllm.model.RemoteModel;
import com.ccs.localllm.model.RemoteModelDetails;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Backs the details sheet: fetches the model card and file listing, then keeps every row
 * in sync with the shared {@link ModelDownloadManager} — including downloads that were
 * started before this sheet was opened.
 */
public final class ModelDetailsPresenter implements ModelDownloadManager.Listener {

    public interface View {

        void showLoading();

        void showDetails(RemoteModelDetails details);

        void showRows(List<ModelFileRow> rows);

        void showRowUpdate(ModelFileRow row);

        void showError(Throwable error);

        void showDownloadStarted();

        void showDownloadCompleted(String modelName);

        void showDownloadFailed(Throwable error);

        void showDownloadCancelled();

        /** The weights exceed what this phone can run; the user decides whether to go on. */
        void confirmOversizeDownload(ModelFileRow row, long recommendedMaxBytes);
    }

    private final ModelCatalog catalog;
    private final ModelDownloadManager downloadManager;
    private final ModelStore store;
    private final DeviceProfiler profiler;
    private final Async async;

    private final Set<String> installedFileNames = new HashSet<>();

    private View view;
    private RemoteModel model;
    private RemoteModelDetails details;
    private DeviceFitPolicy fitPolicy;
    private Cancellable pendingLoad = Cancellable.NONE;

    public ModelDetailsPresenter(ModelCatalog catalog, ModelDownloadManager downloadManager,
                                 ModelStore store, DeviceProfiler profiler, Async async) {
        this.catalog = catalog;
        this.downloadManager = downloadManager;
        this.store = store;
        this.profiler = profiler;
        this.async = async;
    }

    public void attach(View view) {
        this.view = view;
        downloadManager.addListener(this);
    }

    public void detach() {
        downloadManager.removeListener(this);
        pendingLoad.cancel();
        this.view = null;
    }

    public void load(RemoteModel model) {
        this.model = model;
        pendingLoad.cancel();
        if (view != null) {
            view.showLoading();
        }
        pendingLoad = async.load(() -> {
            RemoteModelDetails loaded = catalog.details(model);
            refreshInstalledNames();
            fitPolicy = new DeviceFitPolicy(profiler.profile());
            return loaded;
        }, new Callback<RemoteModelDetails>() {
            @Override
            public void onSuccess(RemoteModelDetails loaded) {
                details = loaded;
                if (view != null) {
                    view.showDetails(loaded);
                    view.showRows(buildRows());
                }
            }

            @Override
            public void onError(Throwable error) {
                if (view != null) {
                    view.showError(error);
                }
            }
        });
    }

    /** Starts the download, or cancels it when the same row is tapped again. */
    public void onFileAction(ModelFileRow row) {
        if (row.status() == ModelFileRow.Status.INSTALLED) {
            return;
        }
        if (row.status() == ModelFileRow.Status.DOWNLOADING) {
            downloadManager.cancel(row.localFileName());
            return;
        }
        if (row.status() == ModelFileRow.Status.PROJECTOR_MISSING) {
            startDownload(row);
            return;
        }
        if (!row.fitsDevice() && view != null && fitPolicy != null) {
            view.confirmOversizeDownload(row, fitPolicy.maxRunnableFileBytes());
            return;
        }
        startDownload(row);
    }

    /** Downloads regardless of the size verdict, after the user confirmed. */
    public void forceDownload(ModelFileRow row) {
        startDownload(row);
    }

    private void startDownload(ModelFileRow row) {
        DownloadRequest request = requestFor(row.file());
        downloadManager.enqueue(row.projector() == null
                ? request
                : request.withProjector(requestFor(row.projector())));
        if (view != null) {
            view.showDownloadStarted();
            view.showRows(buildRows());
        }
    }

    private DownloadRequest requestFor(ModelFile file) {
        return DownloadRequest.of(model.repositoryId(), file,
                catalog.downloadUrl(model.repositoryId(), file.path()));
    }

    @Override
    public void onProgress(String localFileName, DownloadProgress progress) {
        ModelFileRow row = rowFor(localFileName);
        if (row != null && view != null) {
            view.showRowUpdate(row);
        }
    }

    @Override
    public void onCompleted(String localFileName, InstalledModel installed) {
        installedFileNames.add(localFileName);
        if (installed.projector() != null) {
            installedFileNames.add(installed.projector().getName());
        }
        if (view == null || !belongsToThisModel(localFileName)) {
            return;
        }
        view.showDownloadCompleted(installed.displayName());
        view.showRows(buildRows());
    }

    @Override
    public void onFailed(String localFileName, Throwable error) {
        if (view != null && belongsToThisModel(localFileName)) {
            view.showDownloadFailed(error);
            view.showRows(buildRows());
        }
    }

    @Override
    public void onCancelled(String localFileName) {
        if (view != null && belongsToThisModel(localFileName)) {
            view.showDownloadCancelled();
            view.showRows(buildRows());
        }
    }

    /** The manager is shared, so events for other repositories have to be ignored here. */
    private boolean belongsToThisModel(String localFileName) {
        return rowFor(localFileName) != null;
    }

    private List<ModelFileRow> buildRows() {
        List<ModelFileRow> rows = new ArrayList<>();
        if (details == null) {
            return rows;
        }
        for (ModelFile file : details.files()) {
            rows.add(toRow(file));
        }
        return rows;
    }

    private ModelFileRow rowFor(String localFileName) {
        if (details == null) {
            return null;
        }
        for (ModelFile file : details.files()) {
            if (localName(file).equals(localFileName)) {
                return toRow(file);
            }
        }
        return null;
    }

    private ModelFileRow toRow(ModelFile file) {
        String localName = localName(file);
        ModelFile projector = details.projector();
        // Until the profile is measured, assume a fit rather than warn about nothing.
        boolean fits = fitPolicy == null || fitPolicy.fits(file, projector);
        if (downloadManager.isActive(localName)) {
            return new ModelFileRow(file, projector, localName, ModelFileRow.Status.DOWNLOADING,
                    downloadManager.progressOf(localName), fits);
        }
        return new ModelFileRow(file, projector, localName, storedStatus(localName, projector),
                null, fits);
    }

    private ModelFileRow.Status storedStatus(String localName, ModelFile projector) {
        if (!installedFileNames.contains(localName)) {
            return ModelFileRow.Status.AVAILABLE;
        }
        return projector == null || installedFileNames.contains(localName(projector))
                ? ModelFileRow.Status.INSTALLED
                : ModelFileRow.Status.PROJECTOR_MISSING;
    }

    private String localName(ModelFile file) {
        return LocalFileNames.forRepositoryFile(model.repositoryId(), file.path());
    }

    private void refreshInstalledNames() {
        installedFileNames.clear();
        for (InstalledModel installed : store.installed()) {
            installedFileNames.add(installed.fileName());
            if (installed.projector() != null) {
                installedFileNames.add(installed.projector().getName());
            }
        }
    }
}
