package com.ccs.localllm.ui.models;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.ccs.localllm.R;
import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.ByteSizes;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.databinding.SheetInstalledModelsBinding;
import com.ccs.localllm.di.ServiceLocator;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.model.InstalledModel;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

/** Lets the user switch between downloaded models or remove the ones they no longer need. */
public final class InstalledModelsSheet extends BottomSheetDialogFragment
        implements InstalledModelAdapter.Listener {

    /** Implemented by the hosting activity. */
    public interface Host {

        void onModelChosen(InstalledModel model);

        void onModelRemoved(String fileName);

        void onCatalogRequested();
    }

    private static final String TAG = "installed-models";

    private SheetInstalledModelsBinding binding;
    private InstalledModelAdapter adapter;
    private ModelStore store;
    private AppSettings settings;
    private ConversationService conversation;
    private Async async;
    private Host host;

    public static void show(FragmentManager fragmentManager) {
        new InstalledModelsSheet().show(fragmentManager, TAG);
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (!(context instanceof Host)) {
            throw new IllegalStateException(context.getClass().getSimpleName()
                    + " must implement InstalledModelsSheet.Host");
        }
        host = (Host) context;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = SheetInstalledModelsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ServiceLocator services = ServiceLocator.get();
        store = services.modelStore();
        settings = services.settings();
        conversation = services.conversationService();
        async = services.async();

        adapter = new InstalledModelAdapter(this);
        binding.recyclerModels.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerModels.setAdapter(adapter);
        binding.buttonOpenCatalog.setOnClickListener(button -> {
            host.onCatalogRequested();
            dismiss();
        });
        reload();
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onModelSelected(InstalledModel model) {
        host.onModelChosen(model);
        dismiss();
    }

    @Override
    public void onModelDeleteRequested(InstalledModel model) {
        // Only weights held in memory are undeletable. A model that merely failed to load is
        // still "selected" in settings, and that must not trap the user with a broken file.
        if (isLoadedInRuntime(model)) {
            notifyUser(getString(R.string.models_delete_active));
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.models_delete_title)
                .setMessage(getString(R.string.models_delete_message, model.displayName()))
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_delete, (dialog, which) -> delete(model))
                .show();
    }

    private boolean isLoadedInRuntime(InstalledModel model) {
        InstalledModel loaded = conversation.activeModel();
        return conversation.isReady() && loaded != null
                && loaded.fileName().equals(model.fileName());
    }

    private void delete(InstalledModel model) {
        async.load(() -> store.delete(model.fileName()), new Callback<Boolean>() {
            @Override
            public void onSuccess(Boolean deleted) {
                host.onModelRemoved(model.fileName());
                notifyUser(getString(R.string.models_deleted));
                reload();
            }

            @Override
            public void onError(Throwable error) {
                notifyUser(String.valueOf(error.getMessage()));
            }
        });
    }

    private void reload() {
        async.load(store::installed, new Callback<List<InstalledModel>>() {
            @Override
            public void onSuccess(List<InstalledModel> models) {
                if (binding == null) {
                    return;
                }
                adapter.submit(models, settings.activeModelFileName());
                binding.textEmpty.setVisibility(models.isEmpty() ? View.VISIBLE : View.GONE);
                binding.textFreeSpace.setText(getString(R.string.models_free_space,
                        ByteSizes.format(store.availableSpaceBytes())));
            }

            @Override
            public void onError(Throwable error) {
                notifyUser(String.valueOf(error.getMessage()));
            }
        });
    }

    private void notifyUser(String message) {
        if (binding != null) {
            Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
        }
    }
}
