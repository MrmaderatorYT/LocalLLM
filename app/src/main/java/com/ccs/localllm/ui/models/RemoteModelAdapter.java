package com.ccs.localllm.ui.models;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.R;
import com.ccs.localllm.core.Counts;
import com.ccs.localllm.databinding.ItemRemoteModelBinding;
import com.ccs.localllm.model.RemoteModel;

import java.util.ArrayList;
import java.util.List;

/** Search results from the Hugging Face Hub. */
final class RemoteModelAdapter extends RecyclerView.Adapter<RemoteModelAdapter.RemoteModelViewHolder> {

    interface Listener {
        void onModelSelected(RemoteModel model);
    }

    private final List<RemoteModel> models = new ArrayList<>();
    private final Listener listener;

    RemoteModelAdapter(Listener listener) {
        this.listener = listener;
    }

    void submit(List<RemoteModel> items) {
        models.clear();
        models.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RemoteModelViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new RemoteModelViewHolder(ItemRemoteModelBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RemoteModelViewHolder holder, int position) {
        holder.bind(models.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return models.size();
    }

    static final class RemoteModelViewHolder extends RecyclerView.ViewHolder {

        private final ItemRemoteModelBinding binding;

        RemoteModelViewHolder(ItemRemoteModelBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(RemoteModel model, Listener listener) {
            binding.textModelName.setText(model.name());
            binding.textModelAuthor.setText(model.hasAuthor()
                    ? model.author()
                    : binding.getRoot().getContext().getString(R.string.catalog_author_unknown));
            binding.textModelDownloads.setText(binding.getRoot().getContext().getString(
                    R.string.catalog_downloads, Counts.compact(model.downloads())));
            binding.textModelLikes.setText(binding.getRoot().getContext().getString(
                    R.string.catalog_likes, Counts.compact(model.likes())));
            binding.getRoot().setOnClickListener(view -> listener.onModelSelected(model));
        }
    }
}
