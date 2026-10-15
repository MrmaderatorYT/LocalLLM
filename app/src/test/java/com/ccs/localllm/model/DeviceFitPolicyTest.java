package com.ccs.localllm.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Verifies the memory budget against realistic phone configurations. */
public class DeviceFitPolicyTest {

    private static final long GB = 1024L * 1024 * 1024;

    /** Typical idle state: about half of RAM is free. */
    private static DeviceFitPolicy phoneWith(double ramGb, double freeStorageGb) {
        return phoneWith(ramGb, ramGb / 2, freeStorageGb);
    }

    private static DeviceFitPolicy phoneWith(double ramGb, double availableRamGb,
                                             double freeStorageGb) {
        return new DeviceFitPolicy(new DeviceProfile((long) (ramGb * GB),
                (long) (availableRamGb * GB), (long) (freeStorageGb * GB), 8, "arm64-v8a"));
    }

    @Test
    public void contextShrinksOnSmallerDevices() {
        assertEquals(4096, phoneWith(12, 64).recommendedContextTokens());
        assertEquals(3072, phoneWith(8, 64).recommendedContextTokens());
        assertEquals(2048, phoneWith(6, 64).recommendedContextTokens());
        assertEquals(1536, phoneWith(4, 64).recommendedContextTokens());
    }

    @Test
    public void eightGigabytePhoneTakesFourBillionButNotEight() {
        DeviceFitPolicy policy = phoneWith(8, 64);
        assertTrue(policy.fitsInMemory((long) (2.5 * GB)));   // 4B at Q4_K_M
        assertFalse(policy.fitsInMemory((long) (4.9 * GB)));  // 8B at Q4_K_M
    }

    @Test
    public void twelveGigabytePhoneTakesEightBillion() {
        assertTrue(phoneWith(12, 64).fitsInMemory((long) (4.9 * GB)));
    }

    @Test
    public void fourGigabytePhoneOnlyTakesTinyModels() {
        DeviceFitPolicy policy = phoneWith(4, 64);
        assertTrue(policy.fitsInMemory((long) (0.4 * GB)));   // 0.6B at Q4_K_M
        assertFalse(policy.fitsInMemory((long) (2.5 * GB)));  // 4B at Q4_K_M
    }

    /**
     * The case that actually stalled a device: 3.7 GB of RAM with 1.3 GB free, and a 1.2 GB
     * F16 build of a 0.6B model. It has to be rejected — the quantised build of the very same
     * model is a third of the size and does fit.
     */
    @Test
    public void rejectsUnquantisedWeightsOnALowMemoryPhone() {
        DeviceFitPolicy policy = phoneWith(3.7, 1.3, 40);
        assertFalse(policy.fitsInMemory((long) (1.198 * GB)));  // 0.6B at F16
        assertTrue(policy.fitsInMemory((long) (0.4 * GB)));     // 0.6B at Q4_K_M
    }

    @Test
    public void aFullDiskBlocksAModelThatWouldFitInMemory() {
        DeviceFitPolicy policy = phoneWith(12, 2);
        assertTrue(policy.fitsInMemory((long) (4.9 * GB)));
        assertFalse(policy.fitsOnDisk((long) (4.9 * GB)));
    }

    /** A momentarily stuffed device must not reject everything. */
    @Test
    public void treatsVeryLowFreeMemoryAsAFloorNotAsTheTruth() {
        DeviceFitPolicy starved = phoneWith(8, 0.2, 64);
        assertTrue(starved.fitsInMemory((long) (1.5 * GB)));
    }

    @Test
    public void unknownSizeInTheNameKeepsTheModelVisible() {
        DeviceFitPolicy policy = phoneWith(4, 64);
        RemoteModel unnamed = RemoteModel.of("someone/dolphin-venice-GGUF", 10, 1, "");
        RemoteModel huge = RemoteModel.of("someone/Llama-70B-GGUF", 10, 1, "");

        assertTrue(policy.isPlausibleFor(unnamed));
        assertFalse(policy.isPlausibleFor(huge));
    }
}
