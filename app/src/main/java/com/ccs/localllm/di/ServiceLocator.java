package com.ccs.localllm.di;

import android.content.Context;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.core.Async;
import com.ccs.localllm.data.catalog.ModelCatalog;
import com.ccs.localllm.data.catalog.hf.HuggingFaceCatalog;
import com.ccs.localllm.data.chat.ChatRepository;
import com.ccs.localllm.data.device.DeviceProfiler;
import com.ccs.localllm.data.download.HttpFileTransfer;
import com.ccs.localllm.data.download.ModelDownloadManager;
import com.ccs.localllm.data.net.HttpConnections;
import com.ccs.localllm.data.net.HttpTextFetcher;
import com.ccs.localllm.data.media.AttachmentStore;
import com.ccs.localllm.data.media.AudioImporter;
import com.ccs.localllm.data.media.ImageImporter;
import com.ccs.localllm.data.media.VoiceRecorder;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.llm.LlamaCppEngine;
import com.ccs.localllm.model.DeviceFitPolicy;
import com.ccs.localllm.llm.ModelRuntime;
import com.ccs.localllm.llm.prompt.ConversationRecap;
import com.ccs.localllm.llm.prompt.SystemPromptFactory;
import com.ccs.localllm.ui.text.MarkwonRichTextRenderer;
import com.ccs.localllm.ui.text.RichTextRenderer;

/**
 * Composition root: the only place that knows how the application's objects are wired.
 *
 * <p>Everything here is a process-wide singleton, created once from
 * {@code LocalLlmApplication}. Screens ask for collaborators instead of constructing them,
 * which keeps activities free of infrastructure details.
 */
public final class ServiceLocator {

    private static volatile ServiceLocator instance;

    private final AppExecutors executors;
    private final Async async;
    private final AppSettings settings;
    private final ModelStore modelStore;
    private final DeviceProfiler deviceProfiler;
    private final AttachmentStore attachmentStore;
    private final ImageImporter imageImporter;
    private final AudioImporter audioImporter;
    private final VoiceRecorder voiceRecorder;
    private final ChatRepository chatRepository;
    private final ModelCatalog modelCatalog;
    private final ModelDownloadManager downloadManager;
    private final ConversationService conversationService;

    private ServiceLocator(Context application) {
        HttpConnections connections = new HttpConnections();

        this.executors = new AppExecutors();
        this.async = new Async(executors);
        this.settings = new AppSettings(application);
        this.modelStore = new ModelStore(application);
        this.deviceProfiler = new DeviceProfiler(application, modelStore);
        this.attachmentStore = new AttachmentStore(application);
        this.imageImporter = new ImageImporter(application.getContentResolver(), attachmentStore);
        this.audioImporter = new AudioImporter(application.getContentResolver(), attachmentStore);
        this.voiceRecorder = new VoiceRecorder(executors, attachmentStore);
        this.chatRepository = new ChatRepository(application, attachmentStore);
        this.modelCatalog = new HuggingFaceCatalog(new HttpTextFetcher(connections));
        this.downloadManager = new ModelDownloadManager(
                executors, new HttpFileTransfer(connections), modelStore);
        this.conversationService = new ConversationService(
                executors,
                chatRepository,
                new ModelRuntime(new LlamaCppEngine(
                        application.getApplicationInfo().nativeLibraryDir,
                        // RAM only: this runs on the main thread during application start-up.
                        DeviceFitPolicy.contextTokensFor(deviceProfiler.totalRamBytes()))),
                new SystemPromptFactory(new ConversationRecap()),
                attachmentStore.workDirectory(),
                settings);
    }

    public static void initialize(Context application) {
        if (instance == null) {
            synchronized (ServiceLocator.class) {
                if (instance == null) {
                    instance = new ServiceLocator(application.getApplicationContext());
                }
            }
        }
    }

    public static ServiceLocator get() {
        ServiceLocator locator = instance;
        if (locator == null) {
            throw new IllegalStateException("ServiceLocator.initialize() was never called");
        }
        return locator;
    }

    public AppExecutors executors() {
        return executors;
    }

    public Async async() {
        return async;
    }

    public AppSettings settings() {
        return settings;
    }

    public ModelStore modelStore() {
        return modelStore;
    }

    public DeviceProfiler deviceProfiler() {
        return deviceProfiler;
    }

    public AttachmentStore attachmentStore() {
        return attachmentStore;
    }

    public ImageImporter imageImporter() {
        return imageImporter;
    }

    public AudioImporter audioImporter() {
        return audioImporter;
    }

    public VoiceRecorder voiceRecorder() {
        return voiceRecorder;
    }

    public ChatRepository chatRepository() {
        return chatRepository;
    }

    public ModelCatalog modelCatalog() {
        return modelCatalog;
    }

    public ModelDownloadManager downloadManager() {
        return downloadManager;
    }

    public ConversationService conversationService() {
        return conversationService;
    }

    /**
     * Rich text has to be built per screen: Markwon resolves Material You colours from the
     * themed context of the activity that will display it.
     */
    public RichTextRenderer newRichTextRenderer(Context themedContext) {
        return new MarkwonRichTextRenderer(themedContext);
    }
}
