package com.ccs.localllm.ui.models;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.R;
import com.ccs.localllm.core.ByteSizes;
import com.ccs.localllm.core.Texts;
import com.ccs.localllm.databinding.ItemModelFileBinding;
import com.ccs.localllm.model.DownloadProgress;

import java.util.ArrayList;
import java.util.List;

/** GGUF files of one repository, each with its own download control and progress. */
final class ModelFileAdapter extends RecyclerView.Adapter<ModelFileAdapter.ModelFileViewHolder> {

    interface Listener {
        void onFileActionRequested(ModelFileRow row);
    }

    private final List<ModelFileRow> rows = new ArrayList<>();
    private final Listener listener;

    ModelFileAdapter(Listener listener) {
        this.listener = listener;
    }

    void submit(List<ModelFileRow> items) {
        rows.clear();
        rows.addAll(items);
        notifyDataSetChanged();
    }

    /** Refreshes a single row, so streaming progress does not rebuild the whole list. */
    void updateRow(ModelFileRow row) {
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).localFileName().equals(row.localFileName())) {
                rows.set(index, row);
                notifyItemChanged(index);
                return;
            }
        }
    }

    @NonNull
    @Override
    public ModelFileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ModelFileViewHolder(ItemModelFileBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ModelFileViewHolder holder, int position) {
        holder.bind(rows.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static final class ModelFileViewHolder extends RecyclerView.ViewHolder {

        private final ItemModelFileBinding binding;

        ModelFileViewHolder(ItemModelFileBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(ModelFileRow row, Listener listener) {
            binding.textFileName.setText(row.file().fileName());
            binding.textFileSize.setText(size(row));
            bindWarning(row);
            bindQuantization(row);
            bindStatus(row);
            binding.buttonAction.setOnClickListener(view -> listener.onFileActionRequested(row));
        }

        private String size(ModelFileRow row) {
            String weights = ByteSizes.format(row.file().sizeBytes());
            return row.projector() == null ? weights : context().getString(
                    R.string.details_size_with_projector, weights,
                    ByteSizes.format(row.projector().sizeBytes()));
        }

        /** Size is the harder limit, so it wins when a file is both oversized and unquantised. */
        private void bindWarning(ModelFileRow row) {
            if (!row.fitsDevice()) {
                binding.textOversize.setVisibility(View.VISIBLE);
                binding.textOversize.setText(R.string.details_too_large);
            } else if (row.file().isUnquantised()) {
                binding.textOversize.setVisibility(View.VISIBLE);
                binding.textOversize.setText(R.string.details_unquantised);
            } else {
                binding.textOversize.setVisibility(View.GONE);
            }
        }

        private void bindQuantization(ModelFileRow row) {
            String quantization = row.file().quantization();
            binding.textQuantization.setVisibility(
                    Texts.isBlank(quantization) ? View.GONE : View.VISIBLE);
            binding.textQuantization.setText(quantization);
        }

        private void bindStatus(ModelFileRow row) {
            switch (row.status()) {
                case INSTALLED:
                    showInstalled();
                    break;
                case DOWNLOADING:
                    showDownloading(row.progress());
                    break;
                case PROJECTOR_MISSING:
                    showAvailable();
                    binding.textStatus.setVisibility(View.VISIBLE);
                    binding.textStatus.setText(R.string.details_projector_missing);
                    break;
                default:
                    showAvailable();
                    break;
            }
        }

        private void showInstalled() {
            binding.buttonAction.setImageResource(R.drawable.ic_check_circle);
            binding.buttonAction.setEnabled(false);
            binding.buttonAction.setContentDescription(context().getString(R.string.details_installed));
            binding.progressDownload.setVisibility(View.GONE);
            binding.textStatus.setVisibility(View.VISIBLE);
            binding.textStatus.setText(R.string.details_installed);
        }

        private void showAvailable() {
            binding.buttonAction.setImageResource(R.drawable.ic_download);
            binding.buttonAction.setEnabled(true);
            binding.buttonAction.setContentDescription(context().getString(R.string.cd_download_file));
            binding.progressDownload.setVisibility(View.GONE);
            binding.textStatus.setVisibility(View.GONE);
        }

        private void showDownloading(DownloadProgress progress) {
            binding.buttonAction.setImageResource(R.drawable.ic_close);
            binding.buttonAction.setEnabled(true);
            binding.buttonAction.setContentDescription(context().getString(R.string.cd_cancel_download));
            binding.progressDownload.setVisibility(View.VISIBLE);
            binding.textStatus.setVisibility(View.VISIBLE);

            if (progress == null) {
                binding.progressDownload.setIndeterminate(true);
                binding.textStatus.setText(R.string.download_waiting);
                return;
            }
            boolean known = progress.hasKnownTotal();
            binding.progressDownload.setIndeterminate(!known);
            if (known) {
                binding.progressDownload.setProgressCompat(progress.percent(), true);
            }
            binding.textStatus.setText(context().getString(R.string.download_progress,
                    ByteSizes.format(progress.downloadedBytes()),
                    ByteSizes.format(progress.totalBytes()),
                    ByteSizes.formatSpeed(progress.bytesPerSecond())));
        }

        private android.content.Context context() {
            return binding.getRoot().getContext();
        }
    }
}
