package com.ccs.localllm.ui.models;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.ccs.localllm.R;
import com.ccs.localllm.core.ByteSizes;
import com.ccs.localllm.databinding.ActivityModelCatalogBinding;
import com.ccs.localllm.di.ServiceLocator;
import com.ccs.localllm.model.DeviceFitPolicy;
import com.ccs.localllm.model.DeviceProfile;
import com.ccs.localllm.model.MediaFilter;
import com.ccs.localllm.model.ModelQuery;
import com.ccs.localllm.model.RemoteModel;
import com.ccs.localllm.ui.common.Debouncer;
import com.google.android.material.chip.Chip;

import java.util.List;

/**
 * Search over the Hugging Face Hub with filters: models that take photos or speech, uncensored
 * models, and models this phone can actually run. Tapping a result opens {@link ModelDetailsSheet}.
 */
public final class ModelCatalogActivity extends AppCompatActivity
        implements CatalogPresenter.View, RemoteModelAdapter.Listener {

    private static final long SEARCH_DELAY_MS = 450L;
    private static final String INITIAL_QUERY = "gguf";
    private static final String EXTRA_MEDIA = "media";

    private ActivityModelCatalogBinding binding;
    private RemoteModelAdapter adapter;
    private CatalogPresenter presenter;

    private final Debouncer searchDebouncer = new Debouncer(SEARCH_DELAY_MS);

    /** @param media the filter to open the catalogue with. */
    public static Intent intent(Context context, MediaFilter media) {
        return new Intent(context, ModelCatalogActivity.class).putExtra(EXTRA_MEDIA, media.name());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityModelCatalogBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ServiceLocator services = ServiceLocator.get();
        presenter = new CatalogPresenter(services.modelCatalog(), services.deviceProfiler(),
                services.async());
        adapter = new RemoteModelAdapter(this);

        binding.toolbar.setNavigationOnClickListener(view -> finish());
        binding.recyclerModels.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerModels.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(this::runSearch);
        bindSearchInput();
        bindSuggestionChips();
        checkRequestedFilter();
        bindFilters();

        presenter.attach(this);
        presenter.loadDeviceProfile();
        binding.editSearch.setText(INITIAL_QUERY);
        runSearch();
    }

    @Override
    protected void onDestroy() {
        searchDebouncer.cancel();
        presenter.detach();
        binding = null;
        super.onDestroy();
    }

    @Override
    public void onModelSelected(RemoteModel model) {
        ModelDetailsSheet.show(getSupportFragmentManager(), model);
    }

    @Override
    public void showLoading() {
        binding.stateContainer.setVisibility(View.VISIBLE);
        binding.progressCatalog.setVisibility(View.VISIBLE);
        binding.textState.setVisibility(View.GONE);
        binding.recyclerModels.setVisibility(View.GONE);
    }

    @Override
    public void showModels(List<RemoteModel> models) {
        binding.swipeRefresh.setRefreshing(false);
        binding.stateContainer.setVisibility(View.GONE);
        binding.recyclerModels.setVisibility(View.VISIBLE);
        adapter.submit(models);
        binding.recyclerModels.scrollToPosition(0);
    }

    @Override
    public void showEmpty(String query, boolean deviceFiltered) {
        // An empty field means the catalogue searched its default term, so name that instead.
        String shown = query.isEmpty() ? INITIAL_QUERY : query;
        showState(deviceFiltered
                ? getString(R.string.catalog_empty_device_fit, shown, getString(R.string.device_fit_title))
                : getString(R.string.catalog_empty, shown));
    }

    @Override
    public void showError(Throwable error) {
        showState(getString(R.string.catalog_failed, String.valueOf(error.getMessage())));
    }

    /** Turns the measured hardware into the hint under the switch. */
    @Override
    public void showDeviceProfile(DeviceFitPolicy policy) {
        DeviceProfile device = policy.profile();
        binding.textDeviceSummary.setText(getString(R.string.device_summary,
                ByteSizes.format(device.totalRamBytes()),
                device.cpuCores(),
                ByteSizes.format(device.freeStorageBytes()),
                device.primaryAbi(),
                ByteSizes.format(policy.maxRunnableFileBytes()),
                getString(R.string.device_summary_billions, policy.maxParameterBillions())));
    }

    private void runSearch() {
        presenter.search(currentQuery(), binding.switchDeviceFit.isChecked());
    }

    private void showState(String message) {
        binding.swipeRefresh.setRefreshing(false);
        binding.recyclerModels.setVisibility(View.GONE);
        binding.stateContainer.setVisibility(View.VISIBLE);
        binding.progressCatalog.setVisibility(View.GONE);
        binding.textState.setVisibility(View.VISIBLE);
        binding.textState.setText(message);
    }

    private void bindSearchInput() {
        binding.editSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op: only the final text matters.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                // No-op: the debounced afterTextChanged does the work.
            }

            @Override
            public void afterTextChanged(Editable editable) {
                searchDebouncer.submit(ModelCatalogActivity.this::runSearch);
            }
        });
    }

    private void bindSuggestionChips() {
        for (String suggestion : getResources().getStringArray(R.array.catalog_suggestions)) {
            Chip chip = (Chip) getLayoutInflater()
                    .inflate(R.layout.view_suggestion_chip, binding.chipGroupSuggestions, false);
            chip.setText(suggestion);
            binding.chipGroupSuggestions.addView(chip);
        }
        binding.chipGroupSuggestions.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            Chip chip = group.findViewById(checkedIds.get(0));
            binding.editSearch.setText(chip.getText());
            binding.editSearch.setSelection(chip.getText().length());
        });
    }

    private void checkRequestedFilter() {
        String media = getIntent().getStringExtra(EXTRA_MEDIA);
        binding.chipPhotos.setChecked(MediaFilter.PHOTOS.name().equals(media));
        binding.chipSpeech.setChecked(MediaFilter.SPEECH.name().equals(media));
    }

    /** The filters re-run the current query immediately and leave the search text alone. */
    private void bindFilters() {
        binding.chipGroupFilters.setOnCheckedStateChangeListener((group, checkedIds) -> runSearch());
        binding.switchDeviceFit.setOnCheckedChangeListener((button, checked) -> runSearch());
    }

    private ModelQuery currentQuery() {
        MediaFilter media = binding.chipPhotos.isChecked() ? MediaFilter.PHOTOS
                : binding.chipSpeech.isChecked() ? MediaFilter.SPEECH : MediaFilter.ANY;
        String text = String.valueOf(binding.editSearch.getText());
        if (media != MediaFilter.ANY && INITIAL_QUERY.equals(text.trim())) {
            // The prefilled term is only a stand-in for "everything".
            text = "";
        }
        return new ModelQuery(text, binding.chipUncensored.isChecked(), media);
    }
}
