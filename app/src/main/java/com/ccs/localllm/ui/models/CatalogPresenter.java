package com.ccs.localllm.ui.models;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.data.catalog.ModelCatalog;
import com.ccs.localllm.data.device.DeviceProfiler;
import com.ccs.localllm.model.DeviceFitPolicy;
import com.ccs.localllm.model.ModelQuery;
import com.ccs.localllm.model.RemoteModel;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs Hugging Face searches and applies the filters the user turned on, keeping only the
 * most recent request alive.
 */
public final class CatalogPresenter {

    public interface View {

        void showLoading();

        void showModels(List<RemoteModel> models);

        void showEmpty(String query, boolean deviceFiltered);

        void showError(Throwable error);

        void showDeviceProfile(DeviceFitPolicy policy);
    }

    private final ModelCatalog catalog;
    private final DeviceProfiler profiler;
    private final Async async;

    private View view;
    private Cancellable pendingSearch = Cancellable.NONE;

    public CatalogPresenter(ModelCatalog catalog, DeviceProfiler profiler, Async async) {
        this.catalog = catalog;
        this.profiler = profiler;
        this.async = async;
    }

    public void attach(View view) {
        this.view = view;
    }

    public void detach() {
        pendingSearch.cancel();
        this.view = null;
    }

    /** Measures RAM, cores and free space so the screen can explain its recommendation. */
    public void loadDeviceProfile() {
        async.load(() -> new DeviceFitPolicy(profiler.profile()), new Callback<DeviceFitPolicy>() {
            @Override
            public void onSuccess(DeviceFitPolicy policy) {
                if (view != null) {
                    view.showDeviceProfile(policy);
                }
            }

            @Override
            public void onError(Throwable error) {
                // A missing profile only costs the hint line; searching still works.
            }
        });
    }

    public void search(ModelQuery query, boolean deviceFitOnly) {
        pendingSearch.cancel();
        if (view != null) {
            view.showLoading();
        }
        pendingSearch = async.load(
                () -> deviceFitOnly ? fittingModels(query) : catalog.search(query),
                new Callback<List<RemoteModel>>() {
                    @Override
                    public void onSuccess(List<RemoteModel> models) {
                        if (view == null) {
                            return;
                        }
                        if (models.isEmpty()) {
                            view.showEmpty(query.text(), deviceFitOnly);
                        } else {
                            view.showModels(models);
                        }
                    }

                    @Override
                    public void onError(Throwable error) {
                        if (view != null) {
                            view.showError(error);
                        }
                    }
                });
    }

    private List<RemoteModel> fittingModels(ModelQuery query) throws Exception {
        DeviceFitPolicy policy = new DeviceFitPolicy(profiler.profile());
        List<RemoteModel> fitting = new ArrayList<>();
        for (RemoteModel model : catalog.search(query)) {
            if (policy.isPlausibleFor(model)) {
                fitting.add(model);
            }
        }
        return fitting;
    }
}
