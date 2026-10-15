package com.ccs.localllm.ui.models;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.ccs.localllm.R;
import com.ccs.localllm.core.ByteSizes;
import com.ccs.localllm.core.Counts;
import com.ccs.localllm.core.Texts;
import com.ccs.localllm.databinding.SheetModelDetailsBinding;
import com.ccs.localllm.di.ServiceLocator;
import com.ccs.localllm.model.RemoteModel;
import com.ccs.localllm.model.RemoteModelDetails;
import com.ccs.localllm.ui.text.RichTextRenderer;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Locale;

/**
 * Model card in a bottom sheet: name, author, popularity, description and every GGUF file
 * with its size and a download button.
 */
public final class ModelDetailsSheet extends BottomSheetDialogFragment
        implements ModelDetailsPresenter.View, ModelFileAdapter.Listener {

    private static final String TAG = "model-details";
    private static final String ARG_REPOSITORY_ID = "repository_id";
    private static final String ARG_DOWNLOADS = "downloads";
    private static final String ARG_LIKES = "likes";

    private SheetModelDetailsBinding binding;
    private ModelFileAdapter adapter;
    private ModelDetailsPresenter presenter;
    private RichTextRenderer renderer;
    private RemoteModel model;

    public static void show(FragmentManager fragmentManager, RemoteModel model) {
        Bundle arguments = new Bundle();
        arguments.putString(ARG_REPOSITORY_ID, model.repositoryId());
        arguments.putLong(ARG_DOWNLOADS, model.downloads());
        arguments.putLong(ARG_LIKES, model.likes());

        ModelDetailsSheet sheet = new ModelDetailsSheet();
        sheet.setArguments(arguments);
        sheet.show(fragmentManager, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = SheetModelDetailsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ServiceLocator services = ServiceLocator.get();
        model = readModelArgument();
        renderer = services.newRichTextRenderer(requireContext());
        presenter = new ModelDetailsPresenter(services.modelCatalog(), services.downloadManager(),
                services.modelStore(), services.deviceProfiler(), services.async());
        adapter = new ModelFileAdapter(this);

        binding.recyclerFiles.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerFiles.setAdapter(adapter);
        binding.buttonRetry.setOnClickListener(button -> presenter.load(model));
        showHeader();

        presenter.attach(this);
        presenter.load(model);
    }

    @Override
    public void onDestroyView() {
        presenter.detach();
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onFileActionRequested(ModelFileRow row) {
        presenter.onFileAction(row);
    }

    @Override
    public void showLoading() {
        binding.stateContainer.setVisibility(View.VISIBLE);
        binding.progressDetails.setVisibility(View.VISIBLE);
        binding.textState.setVisibility(View.GONE);
        binding.buttonRetry.setVisibility(View.GONE);
        binding.contentContainer.setVisibility(View.GONE);
    }

    @Override
    public void showDetails(RemoteModelDetails details) {
        binding.stateContainer.setVisibility(View.GONE);
        binding.contentContainer.setVisibility(View.VISIBLE);
        binding.textNoFiles.setVisibility(details.hasFiles() ? View.GONE : View.VISIBLE);
        renderDescription(details.description());
    }

    @Override
    public void showRows(List<ModelFileRow> rows) {
        adapter.submit(rows);
    }

    @Override
    public void showRowUpdate(ModelFileRow row) {
        adapter.updateRow(row);
    }

    @Override
    public void showError(Throwable error) {
        binding.stateContainer.setVisibility(View.VISIBLE);
        binding.progressDetails.setVisibility(View.GONE);
        binding.contentContainer.setVisibility(View.GONE);
        binding.textState.setVisibility(View.VISIBLE);
        binding.textState.setText(getString(R.string.details_failed, String.valueOf(error.getMessage())));
        binding.buttonRetry.setVisibility(View.VISIBLE);
    }

    @Override
    public void confirmOversizeDownload(ModelFileRow row, long recommendedMaxBytes) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.details_oversize_title)
                .setMessage(getString(R.string.details_oversize_message,
                        ByteSizes.format(row.file().sizeBytes()),
                        ByteSizes.format(recommendedMaxBytes)))
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.details_oversize_confirm,
                        (dialog, which) -> presenter.forceDownload(row))
                .show();
    }

    @Override
    public void showDownloadStarted() {
        notifyUser(getString(R.string.download_started));
    }

    @Override
    public void showDownloadCompleted(String modelName) {
        notifyUser(getString(R.string.download_finished, modelName));
    }

    @Override
    public void showDownloadFailed(Throwable error) {
        notifyUser(getString(R.string.download_failed, String.valueOf(error.getMessage())));
    }

    @Override
    public void showDownloadCancelled() {
        notifyUser(getString(R.string.download_cancelled));
    }

    private void showHeader() {
        binding.textModelName.setText(model.name());
        binding.textModelAuthor.setText(model.hasAuthor()
                ? model.author()
                : getString(R.string.catalog_author_unknown));
        binding.textModelStats.setText(String.format(Locale.US, "%s ↓ · %s ♥",
                Counts.compact(model.downloads()), Counts.compact(model.likes())));
    }

    /** The model card is Markdown, so it goes through the same renderer as chat answers. */
    private void renderDescription(String description) {
        if (Texts.isBlank(description)) {
            renderer.renderPlain(binding.textDescription, getString(R.string.details_description_missing));
        } else {
            renderer.render(binding.textDescription, description);
        }
    }

    private RemoteModel readModelArgument() {
        Bundle arguments = requireArguments();
        return RemoteModel.of(
                arguments.getString(ARG_REPOSITORY_ID, ""),
                arguments.getLong(ARG_DOWNLOADS),
                arguments.getLong(ARG_LIKES),
                "");
    }

    private void notifyUser(String message) {
        if (binding != null) {
            Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
        }
    }
}
