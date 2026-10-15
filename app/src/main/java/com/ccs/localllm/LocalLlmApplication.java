package com.ccs.localllm;

import android.app.Application;

import com.ccs.localllm.di.ServiceLocator;
import com.google.android.material.color.DynamicColors;

/** Boots the composition root and turns on Material You theming. */
public final class LocalLlmApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ServiceLocator.initialize(this);
        DynamicColors.applyToActivitiesIfAvailable(this);
    }
}
