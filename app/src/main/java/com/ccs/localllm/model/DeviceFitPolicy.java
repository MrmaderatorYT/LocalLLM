package com.ccs.localllm.model;

/**
 * Decides which weights this phone can run, from a {@link DeviceProfile}.
 *
 * <p>Three costs have to share the memory a process is allowed to hold. The weights are
 * memory-mapped, so resident memory grows to roughly the file size. The KV cache is
 * allocated up front and grows linearly with the context length — for a small model at a
 * long context it can exceed the weights themselves. On top sit the compute graph and the
 * app's own heap.
 *
 * <p>Exceeding the budget does not fail cleanly: the kernel starts evicting mapped pages as
 * fast as llama.cpp touches them, and a model that "almost fits" spends minutes thrashing
 * instead of answering. The numbers below are therefore deliberately conservative.
 */
public final class DeviceFitPolicy {

    /** Share of total RAM a foreground app can hold before Android starts killing it. */
    private static final double USABLE_RAM_FRACTION = 0.6;

    /** Never plan to use every free byte — the rest of the system still needs some. */
    private static final double AVAILABLE_HEADROOM = 0.95;

    /**
     * Floor under the free-memory reading. Available RAM dips for all sorts of transient
     * reasons, and without a floor the same file would be judged differently minute to minute.
     */
    private static final double MIN_AVAILABLE_FRACTION = 0.35;

    /** Compute graph, sampler and app heap, independent of the context length. */
    private static final long BASE_RUNTIME_BYTES = 250L * 1024 * 1024;

    /** Compute graph of an image or audio encoder while it works on one slice. */
    private static final long ENCODER_RUNTIME_BYTES = 200L * 1024 * 1024;

    /**
     * KV cache per token of context, averaged over the small models phones actually run.
     * Layer count and grouped-query width vary, but their product lands close to this for
     * everything from 0.6B to 8B, and the exact figure is unknown until the model is loaded.
     */
    private static final long KV_BYTES_PER_TOKEN = 120L * 1024;

    /** Context sizes paired with the RAM needed to afford their KV cache, largest first. */
    private static final long[] RAM_TIERS_GB = {12, 8, 6};
    private static final int[] CONTEXT_TOKENS = {4096, 3072, 2048};
    private static final int MIN_CONTEXT_TOKENS = 1536;

    /** Headroom left on disk so the device does not end up completely full. */
    private static final long STORAGE_RESERVE_BYTES = 500L * 1024 * 1024;

    /** Bytes per parameter at Q4_K_M, the quantisation most phone users pick. */
    private static final double BYTES_PER_PARAMETER_Q4 = 0.6;

    private static final long GIGABYTE = 1024L * 1024 * 1024;
    private static final double BILLION = 1_000_000_000d;

    private final DeviceProfile profile;

    public DeviceFitPolicy(DeviceProfile profile) {
        this.profile = profile;
    }

    public DeviceProfile profile() {
        return profile;
    }

    /**
     * Context length this device can afford. The KV cache is allocated up front and scales
     * linearly with this, so a phone with little RAM gets a shorter memory rather than a
     * long one it cannot hold.
     */
    public int recommendedContextTokens() {
        return contextTokensFor(profile.totalRamBytes());
    }

    public static int contextTokensFor(long totalRamBytes) {
        long gigabytes = totalRamBytes / GIGABYTE;
        for (int tier = 0; tier < RAM_TIERS_GB.length; tier++) {
            if (gigabytes >= RAM_TIERS_GB[tier]) {
                return CONTEXT_TOKENS[tier];
            }
        }
        return MIN_CONTEXT_TOKENS;
    }

    /** Largest weight file that still leaves room for the KV cache and the runtime. */
    public long maxRunnableFileBytes() {
        return Math.max(0L, memoryBudgetBytes() - runtimeReserveBytes());
    }

    /** Largest model, in billions of parameters, assuming Q4_K_M weights. */
    public double maxParameterBillions() {
        return maxRunnableFileBytes() / (BYTES_PER_PARAMETER_Q4 * BILLION);
    }

    public boolean fitsInMemory(long fileSizeBytes) {
        return fileSizeBytes > 0 && fileSizeBytes <= maxRunnableFileBytes();
    }

    public boolean fitsOnDisk(long fileSizeBytes) {
        return fileSizeBytes + STORAGE_RESERVE_BYTES <= profile.freeStorageBytes();
    }

    /** @param projector the encoder loaded next to the weights, or {@code null}. */
    public boolean fits(ModelFile file, ModelFile projector) {
        if (projector == null) {
            return fitsInMemory(file.sizeBytes()) && fitsOnDisk(file.sizeBytes());
        }
        long size = file.sizeBytes() + projector.sizeBytes();
        return fitsInMemory(size + ENCODER_RUNTIME_BYTES) && fitsOnDisk(size);
    }

    /**
     * Repository-level verdict based on the parameter count in the name. Models whose size
     * cannot be read stay visible: an unknown name is not evidence of a bad fit.
     */
    public boolean isPlausibleFor(RemoteModel model) {
        double parameters = ParameterScale.parseBillions(model.name());
        return !ParameterScale.isKnown(parameters) || parameters <= maxParameterBillions();
    }

    /** What the process can hold: capped by the system's limit and by what is free now. */
    private long memoryBudgetBytes() {
        long byTotal = (long) (profile.totalRamBytes() * USABLE_RAM_FRACTION);
        long floor = (long) (profile.totalRamBytes() * MIN_AVAILABLE_FRACTION);
        long byAvailable = (long) (Math.max(profile.availableRamBytes(), floor) * AVAILABLE_HEADROOM);
        return Math.min(byTotal, byAvailable);
    }

    private long runtimeReserveBytes() {
        return BASE_RUNTIME_BYTES + KV_BYTES_PER_TOKEN * recommendedContextTokens();
    }
}
