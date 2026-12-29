package com.ccs.localllm.ui.models;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Texts;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.model.InstalledModel;

import java.util.List;

/**
 * Keeps the chat screen and the inference runtime pointed at the same model.
 *
 * <p>The choice survives restarts through {@link AppSettings}; when it refers to a model
 * that was deleted, the most recently installed one is used instead.
 */
public final class ModelSelectionController {

    public interface View {

        void showModelLoading();

        void showModelReady(InstalledModel model);

        void showNoModelInstalled();

        void showModelFailure(Throwable error);
    }

    private final ConversationService conversation;
    private final ModelStore store;
    private final AppSettings settings;
    private final Async async;

    private View view;

    public ModelSelectionController(ConversationService conversation, ModelStore store,
                                    AppSettings settings, Async async) {
        this.conversation = conversation;
        this.store = store;
        this.settings = settings;
        this.async = async;
    }

    public void attach(View view) {
        this.view = view;
    }

    public void detach() {
        this.view = null;
    }

    public InstalledModel activeModel() {
        return conversation.activeModel();
    }

    public boolean isReady() {
        return conversation.isReady();
    }

    /** Loads whichever model the user last used; a no-op when it is already running. */
    public void restoreSelection() {
        InstalledModel running = conversation.activeModel();
        if (running != null && conversation.isReady() && !hasNewProjector(running)) {
            notifyReady(running);
            return;
        }
        async.load(this::preferredModel, new Callback<InstalledModel>() {
            @Override
            public void onSuccess(InstalledModel model) {
                if (model == null) {
                    if (view != null) {
                        view.showNoModelInstalled();
                    }
                    return;
                }
                activate(model);
            }

            @Override
            public void onError(Throwable error) {
                notifyFailure(error);
            }
        });
    }

    /** Photo and audio support was downloaded after the model had been loaded without it. */
    private boolean hasNewProjector(InstalledModel running) {
        return running.projector() == null && store.projectorFor(running.fileName()) != null;
    }

    public void select(InstalledModel model) {
        settings.setActiveModelFileName(model.fileName());
        activate(model);
    }

    /** Called after a model file disappeared, so the runtime does not keep a stale choice. */
    public void forgetIfSelected(String fileName) {
        if (settings.activeModelFileName().equals(fileName)) {
            settings.clearActiveModel();
        }
    }

    private void activate(InstalledModel model) {
        if (view != null) {
            view.showModelLoading();
        }
        conversation.activateModel(model, new Callback<InstalledModel>() {
            @Override
            public void onSuccess(InstalledModel loaded) {
                settings.setActiveModelFileName(loaded.fileName());
                notifyReady(loaded);
            }

            @Override
            public void onError(Throwable error) {
                notifyFailure(error);
            }
        });
    }

    private InstalledModel preferredModel() {
        List<InstalledModel> installed = store.installed();
        if (installed.isEmpty()) {
            return null;
        }
        String remembered = settings.activeModelFileName();
        if (!Texts.isBlank(remembered)) {
            for (InstalledModel model : installed) {
                if (model.fileName().equals(remembered)) {
                    return model;
                }
            }
        }
        return installed.get(0);
    }

    private void notifyReady(InstalledModel model) {
        if (view != null) {
            view.showModelReady(model);
        }
    }

    private void notifyFailure(Throwable error) {
        if (view != null) {
            view.showModelFailure(error);
        }
    }
}
