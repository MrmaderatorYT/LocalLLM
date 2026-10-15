package com.ccs.localllm.ui.models;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.R;
import com.ccs.localllm.core.ByteSizes;
import com.ccs.localllm.core.Texts;
import com.ccs.localllm.databinding.ItemInstalledModelBinding;
import com.ccs.localllm.model.InstalledModel;

import java.util.ArrayList;
import java.util.List;

/** Downloaded models with a radio button marking the one in use. */
final class InstalledModelAdapter
        extends RecyclerView.Adapter<InstalledModelAdapter.InstalledModelViewHolder> {

    interface Listener {

        void onModelSelected(InstalledModel model);

        void onModelDeleteRequested(InstalledModel model);
    }

    private final List<InstalledModel> models = new ArrayList<>();
    private final Listener listener;

    private String activeFileName = "";

    InstalledModelAdapter(Listener listener) {
        this.listener = listener;
    }

    void submit(List<InstalledModel> items, String activeFileName) {
        this.activeFileName = Texts.orEmpty(activeFileName);
        models.clear();
        models.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public InstalledModelViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new InstalledModelViewHolder(ItemInstalledModelBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull InstalledModelViewHolder holder, int position) {
        holder.bind(models.get(position), activeFileName, listener);
    }

    @Override
    public int getItemCount() {
        return models.size();
    }

    static final class InstalledModelViewHolder extends RecyclerView.ViewHolder {

        private final ItemInstalledModelBinding binding;

        InstalledModelViewHolder(ItemInstalledModelBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(InstalledModel model, String activeFileName, Listener listener) {
            boolean active = model.fileName().equals(activeFileName);
            binding.textModelName.setText(model.displayName());
            binding.textModelMeta.setText(binding.getRoot().getContext().getString(
                    R.string.models_meta, ByteSizes.format(model.sizeBytes()), origin(model)));
            binding.radioActive.setChecked(active);
            binding.modelRow.setActivated(active);
            binding.modelRow.setOnClickListener(view -> listener.onModelSelected(model));
            binding.buttonDeleteModel.setOnClickListener(
                    view -> listener.onModelDeleteRequested(model));
        }

        private String origin(InstalledModel model) {
            String origin = model.origin();
            return Texts.isBlank(origin)
                    ? binding.getRoot().getContext().getString(R.string.models_origin_unknown)
                    : origin;
        }
    }
}
