package com.ccs.localllm.data.download;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.core.CancellationSignal;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.model.DownloadProgress;
import com.ccs.localllm.model.InstalledModel;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Application-scoped registry of model downloads.
 *
 * <p>Downloads survive screen changes: a transfer keeps running when the sheet that
 * started it goes away, and any listener attached later sees the current progress.
 * Several models can be fetched at the same time; each is keyed by its local file name.
 * A projector travels with its model as one download with one progress bar.
 */
public final class ModelDownloadManager {

    /** All callbacks are delivered on the main thread. */
    public interface Listener {

        default void onProgress(String localFileName, DownloadProgress progress) {
        }

        default void onCompleted(String localFileName, InstalledModel model) {
        }

        default void onFailed(String localFileName, Throwable error) {
        }

        default void onCancelled(String localFileName) {
        }
    }

    private static final long LOCK_POLL_MS = 250L;

    private final AppExecutors executors;
    private final FileTransfer fileTransfer;
    private final ModelStore store;

    /** Two quantisations of one model share a projector and must not write it at once. */
    private final ReentrantLock projectorLock = new ReentrantLock();

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, CancellationSignal> active = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, DownloadProgress> progressByFile = new ConcurrentHashMap<>();

    public ModelDownloadManager(AppExecutors executors, FileTransfer fileTransfer, ModelStore store) {
        this.executors = executors;
        this.fileTransfer = fileTransfer;
        this.store = store;
    }

    public void addListener(Listener listener) {
        listeners.addIfAbsent(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public boolean isActive(String localFileName) {
        return active.containsKey(localFileName);
    }

    public Set<String> activeFileNames() {
        return Collections.unmodifiableSet(new HashSet<>(active.keySet()));
    }

    public DownloadProgress progressOf(String localFileName) {
        return progressByFile.get(localFileName);
    }

    public void enqueue(DownloadRequest request) {
        String fileName = request.localFileName();
        List<DownloadRequest> missing = missingParts(request);
        if (missing.isEmpty()) {
            InstalledModel model = store.installed(fileName);
            notify(listener -> listener.onCompleted(fileName, model));
            return;
        }
        CancellationSignal signal = new CancellationSignal();
        if (active.putIfAbsent(fileName, signal) != null) {
            return;
        }
        progressByFile.put(fileName, new DownloadProgress(0, totalSize(missing), 0));
        executors.io().execute(() -> run(fileName, missing, signal));
    }

    public void cancel(String localFileName) {
        CancellationSignal signal = active.get(localFileName);
        if (signal != null) {
            signal.cancel();
        }
    }

    /** The projector goes first, so a model never appears installed without its eyes and ears. */
    private List<DownloadRequest> missingParts(DownloadRequest request) {
        List<DownloadRequest> parts = new ArrayList<>(2);
        DownloadRequest projector = request.projector();
        if (projector != null && !store.contains(projector.localFileName())) {
            parts.add(projector);
        }
        if (!store.contains(request.localFileName())) {
            parts.add(request);
        }
        return parts;
    }

    private static long totalSize(List<DownloadRequest> parts) {
        long total = 0;
        for (DownloadRequest part : parts) {
            total += part.expectedSizeBytes();
        }
        return total;
    }

    private void run(String fileName, List<DownloadRequest> parts, CancellationSignal signal) {
        Notification outcome = transferAll(fileName, parts, signal);
        // Listeners ask isActive() to draw the row, so it has to be settled before they hear.
        active.remove(fileName);
        progressByFile.remove(fileName);
        notify(outcome);
    }

    private Notification transferAll(String fileName, List<DownloadRequest> parts,
                                     CancellationSignal signal) {
        long total = totalSize(parts);
        long finished = 0;
        try {
            for (DownloadRequest part : parts) {
                long offset = finished;
                FileTransfer.Listener listener = progress -> publishProgress(fileName,
                        new DownloadProgress(offset + progress.downloadedBytes(), total,
                                progress.bytesPerSecond()));
                if (part.localFileName().equals(fileName)) {
                    fetch(part, listener, signal);
                } else {
                    fetchProjector(part, listener, signal);
                }
                finished += part.expectedSizeBytes();
            }
            InstalledModel model = store.installed(fileName);
            return listener -> listener.onCompleted(fileName, model);
        } catch (TransferCancelledException cancelled) {
            return listener -> listener.onCancelled(fileName);
        } catch (Exception error) {
            return listener -> listener.onFailed(fileName, error);
        }
    }

    private void fetch(DownloadRequest part, FileTransfer.Listener listener,
                       CancellationSignal signal) throws IOException {
        File partial = store.partialFor(part.localFileName());
        fileTransfer.transfer(part.url(), partial, listener, signal);
        promote(partial, store.fileFor(part.localFileName()));
    }

    private void fetchProjector(DownloadRequest part, FileTransfer.Listener listener,
                                CancellationSignal signal) throws IOException, InterruptedException {
        while (!projectorLock.tryLock(LOCK_POLL_MS, TimeUnit.MILLISECONDS)) {
            if (signal.isCancelled()) {
                throw new TransferCancelledException();
            }
        }
        try {
            if (!store.contains(part.localFileName())) {
                fetch(part, listener, signal);
            }
        } finally {
            projectorLock.unlock();
        }
    }

    private void promote(File partial, File target) throws IOException {
        if (target.exists() && !target.delete()) {
            throw new IOException("Cannot replace " + target.getName());
        }
        if (!partial.renameTo(target)) {
            throw new IOException("Cannot finalise " + target.getName());
        }
    }

    private void publishProgress(String fileName, DownloadProgress progress) {
        progressByFile.put(fileName, progress);
        notify(listener -> listener.onProgress(fileName, progress));
    }

    private void notify(Notification notification) {
        executors.postToMain(() -> {
            for (Listener listener : listeners) {
                notification.deliverTo(listener);
            }
        });
    }

    private interface Notification {
        void deliverTo(Listener listener);
    }
}
