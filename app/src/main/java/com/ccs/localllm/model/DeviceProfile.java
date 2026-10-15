package com.ccs.localllm.model;

/** Hardware facts that decide which models this phone can actually run. */
public final class DeviceProfile {

    private final long totalRamBytes;
    private final long availableRamBytes;
    private final long freeStorageBytes;
    private final int cpuCores;
    private final String primaryAbi;

    public DeviceProfile(long totalRamBytes, long availableRamBytes, long freeStorageBytes,
                         int cpuCores, String primaryAbi) {
        this.totalRamBytes = totalRamBytes;
        this.availableRamBytes = availableRamBytes;
        this.freeStorageBytes = freeStorageBytes;
        this.cpuCores = cpuCores;
        this.primaryAbi = primaryAbi;
    }

    public long totalRamBytes() {
        return totalRamBytes;
    }

    public long availableRamBytes() {
        return availableRamBytes;
    }

    /** Free space in the directory where weights are stored. */
    public long freeStorageBytes() {
        return freeStorageBytes;
    }

    public int cpuCores() {
        return cpuCores;
    }

    public String primaryAbi() {
        return primaryAbi;
    }
}
