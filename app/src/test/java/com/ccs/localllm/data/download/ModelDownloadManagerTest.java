package com.ccs.localllm.data.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.ccs.localllm.core.DirectExecutors;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.model.DownloadProgress;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.ModelFile;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ModelDownloadManagerTest {

    private static final String REPOSITORY = "ggml-org/Eyes-GGUF";
    private static final ModelFile SMALL = new ModelFile("Eyes-Q4_K_M.gguf", 300);
    private static final ModelFile LARGE = new ModelFile("Eyes-Q8_0.gguf", 500);
    private static final ModelFile PROJECTOR = new ModelFile("mmproj-Eyes-Q8_0.gguf", 100);

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final List<String> transferred = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private String failingUrl = "";
    private DownloadProgress lastProgress;
    private ModelStore store;
    private ModelDownloadManager manager;

    @Before
    public void setUp() {
        store = new ModelStore(folder.getRoot());
        manager = new ModelDownloadManager(DirectExecutors.create(),
                (url, destination, listener, cancellable) -> {
                    if (url.equals(failingUrl)) {
                        throw new IOException("offline");
                    }
                    transferred.add(url);
                    int size = url.contains("mmproj") ? 100 : 300;
                    try (OutputStream output = new FileOutputStream(destination)) {
                        output.write(new byte[size]);
                    }
                    listener.onProgress(new DownloadProgress(size, size, 1));
                }, store);
        manager.addListener(new ModelDownloadManager.Listener() {
            @Override
            public void onProgress(String name, DownloadProgress progress) {
                lastProgress = progress;
            }

            @Override
            public void onCompleted(String name, InstalledModel model) {
                assertFalse("the row is redrawn from this state", manager.isActive(name));
                events.add("completed " + (model.projector() != null));
            }

            @Override
            public void onFailed(String name, Throwable error) {
                assertFalse(manager.isActive(name));
                events.add("failed");
            }
        });
    }

    @Test
    public void projectorComesFirstAndSharesTheProgress() {
        manager.enqueue(request(SMALL).withProjector(request(PROJECTOR)));

        assertEquals(Arrays.asList(PROJECTOR.path(), SMALL.path()), transferred);
        assertEquals(400, lastProgress.totalBytes());
        assertEquals(400, lastProgress.downloadedBytes());
        assertEquals(Arrays.asList("completed true"), events);
        assertEquals("the projector is not a model", 1, store.installed().size());
        assertEquals(400, store.installed().get(0).sizeBytes());
    }

    @Test
    public void projectorIsSharedByQuantisationsAndDeletedWithTheLast() {
        manager.enqueue(request(SMALL).withProjector(request(PROJECTOR)));
        manager.enqueue(request(LARGE).withProjector(request(PROJECTOR)));
        assertEquals(3, transferred.size());

        String small = request(SMALL).localFileName();
        String large = request(LARGE).localFileName();
        assertTrue(store.delete(small));
        assertNotNull(store.projectorFor(large));
        assertTrue(store.delete(large));
        assertEquals(0, folder.getRoot().listFiles().length);
    }

    @Test
    public void projectorIsAddedToAModelInstalledEarlier() {
        manager.enqueue(request(SMALL));
        assertEquals(Arrays.asList("completed false"), events);
        manager.enqueue(request(SMALL).withProjector(request(PROJECTOR)));
        assertEquals(Arrays.asList(SMALL.path(), PROJECTOR.path()), transferred);
        assertEquals(Arrays.asList("completed false", "completed true"), events);
    }

    @Test
    public void failedProjectorLeavesNoBlindModel() {
        failingUrl = PROJECTOR.path();
        manager.enqueue(request(SMALL).withProjector(request(PROJECTOR)));
        assertEquals(Arrays.asList("failed"), events);
        assertTrue(store.installed().isEmpty());
    }

    @Test
    public void projectorOfAnotherRepositoryIsNotUsed() {
        manager.enqueue(DownloadRequest.of("other/Ears-GGUF", PROJECTOR, PROJECTOR.path()));
        manager.enqueue(request(SMALL));
        assertNull(store.projectorFor(request(SMALL).localFileName()));
    }

    private static DownloadRequest request(ModelFile file) {
        return DownloadRequest.of(REPOSITORY, file, file.path());
    }
}
