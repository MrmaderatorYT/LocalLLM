package com.ccs.localllm.data.device;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

import com.ccs.localllm.data.storage.ModelStore;
import com.ccs.localllm.model.DeviceProfile;

/**
 * Reads the current hardware state. Free memory and free storage both drift, so this is
 * measured on demand rather than cached.
 */
public final class DeviceProfiler {

    private static final String UNKNOWN_ABI = "unknown";

    private final Context context;
    private final ModelStore modelStore;

    public DeviceProfiler(Context context, ModelStore modelStore) {
        this.context = context.getApplicationContext();
        this.modelStore = modelStore;
    }

    /** RAM alone, for callers that must not touch the filesystem (such as app start-up). */
    public long totalRamBytes() {
        return memoryInfo().totalMem;
    }

    public DeviceProfile profile() {
        ActivityManager.MemoryInfo memory = memoryInfo();
        return new DeviceProfile(
                memory.totalMem,
                memory.availMem,
                modelStore.availableSpaceBytes(),
                Runtime.getRuntime().availableProcessors(),
                primaryAbi());
    }

    private ActivityManager.MemoryInfo memoryInfo() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ActivityManager activityManager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        activityManager.getMemoryInfo(memory);
        return memory;
    }

    private String primaryAbi() {
        String[] abis = Build.SUPPORTED_ABIS;
        return abis == null || abis.length == 0 ? UNKNOWN_ABI : abis[0];
    }
}
