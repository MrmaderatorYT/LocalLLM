package com.ccs.localllm.data.download;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.core.CancellationSignal;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.model.DownloadProgress;
import com.ccs.localllm.model.InstalledModel;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Application-scoped registry of model downloads.
 *
 * <p>Downloads survive screen changes: a transfer keeps running when the sheet that
 * started it goes away, and any listener attached later sees the current progress.
 * Several models can be fetched at the same time; each is keyed by its local file name.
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

    private final AppExecutors executors;
    private final FileTransfer fileTransfer;
    private final ModelStore store;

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
        if (store.contains(fileName)) {
            notifyCompleted(fileName, new InstalledModel(store.fileFor(fileName)));
            return;
        }
        CancellationSignal signal = new CancellationSignal();
        if (active.putIfAbsent(fileName, signal) != null) {
            return;
        }
        progressByFile.put(fileName, new DownloadProgress(0, request.expectedSizeBytes(), 0));
        executors.io().execute(() -> run(request, signal));
    }

    public void cancel(String localFileName) {
        CancellationSignal signal = active.get(localFileName);
        if (signal != null) {
            signal.cancel();
        }
    }

    private void run(DownloadRequest request, CancellationSignal signal) {
        String fileName = request.localFileName();
        File partial = store.partialFor(fileName);
        try {
            fileTransfer.transfer(request.url(), partial, progress -> publishProgress(fileName, progress), signal);
            File installed = promote(partial, store.fileFor(fileName));
            notifyCompleted(fileName, new InstalledModel(installed));
        } catch (TransferCancelledException cancelled) {
            notify(listener -> listener.onCancelled(fileName));
        } catch (Exception error) {
            notify(listener -> listener.onFailed(fileName, error));
        } finally {
            active.remove(fileName);
        }
    }

    private File promote(File partial, File target) throws IOException {
        if (target.exists() && !target.delete()) {
            throw new IOException("Cannot replace " + target.getName());
        }
        if (!partial.renameTo(target)) {
            throw new IOException("Cannot finalise " + target.getName());
        }
        return target;
    }

    private void publishProgress(String fileName, DownloadProgress progress) {
        progressByFile.put(fileName, progress);
        notify(listener -> listener.onProgress(fileName, progress));
    }

    private void notifyCompleted(String fileName, InstalledModel model) {
        progressByFile.remove(fileName);
        notify(listener -> listener.onCompleted(fileName, model));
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
