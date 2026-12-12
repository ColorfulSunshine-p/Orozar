package dev.orozar.runtime.vulkan;

import java.util.Arrays;

/** GPU-independent checks for the Vulkan engine's pure logic. */
public final class VulkanSelfTest {

    private VulkanSelfTest() {
    }

    public static void main(String[] args) {
        workgroupGeometry();
        adapterClassification();
        pipelineCacheGuard();
        System.out.println("[VulkanSelfTest] ALL CHECKS PASSED");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void workgroupGeometry() {
        check(WorkgroupGeometry.LOCAL_X == 5 && WorkgroupGeometry.LOCAL_Y == 5
                && WorkgroupGeometry.LOCAL_Z == 16, "workgroup geometry must be 5x5x16");
        check(WorkgroupGeometry.WARP0_COLUMNS == 25, "warp 0 must hold 25 columns");
        check(WorkgroupGeometry.LOCAL_INVOCATIONS == 400, "400 threads per workgroup");
        check(WorkgroupGeometry.warp0Coalesced(), "warp 0 coalescing invariant");
        check(WorkgroupGeometry.oddStride(24) == 25, "even stride must round up to odd");
        check(WorkgroupGeometry.oddStride(25) == 25, "odd stride unchanged");
        check(WorkgroupGeometry.oddStride(400) == WorkgroupGeometry.MAX_ODD_SLOTS, "stride cap");
        check(!WorkgroupGeometry.fitsSram(25, 200), "SRAM cap");
        check(WorkgroupGeometry.dispatchGroups(48, 5) == 10, "dispatch group count");
    }

    private static void adapterClassification() {
        check(AdapterClass.classify(AdapterClass.PHYSICAL_DEVICE_TYPE_DISCRETE_GPU,
                AdapterClass.VENDOR_NVIDIA, 0) == AdapterClass.DGPU, "dGPU classification");
        check(AdapterClass.classify(AdapterClass.PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU,
                AdapterClass.VENDOR_AMD, 0) == AdapterClass.AMD_IGPU, "AMD iGPU");
        check(AdapterClass.classify(AdapterClass.PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU,
                AdapterClass.VENDOR_INTEL, 0) == AdapterClass.INTEL_IGPU, "Intel iGPU");
        check(AdapterClass.classify(AdapterClass.PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU,
                AdapterClass.VENDOR_APPLE, AdapterClass.DRIVER_ID_MOLTENVK) == AdapterClass.MAC_IGPU,
                "Apple Silicon via MoltenVK");
        check(AdapterClass.INTEL_IGPU.defaultBatchCap() == 16, "Intel batch cap");
        check(AdapterClass.DGPU.defaultBatchCap() == 48, "dGPU batch cap");
        check(AdapterClass.MAC_IGPU.usesDekkerDs32(), "Mac DS32 coordinate wrap");
    }

    private static void pipelineCacheGuard() {
        byte[] uuid = new byte[16];
        Arrays.fill(uuid, (byte) 0x2A);
        PipelineCacheGuard.Identity identity =
                new PipelineCacheGuard.Identity(0x12345678, 0x10DE, 0x2484, 0x1234, uuid);
        byte[] blob = {1, 2, 3, 4, 5};
        byte[] file = PipelineCacheGuard.wrap(blob, identity);
        check(file.length == PipelineCacheGuard.HEADER_BYTES + blob.length, "cache file length");
        check(PipelineCacheGuard.isValid(file, identity), "valid cache header");
        check(Arrays.equals(PipelineCacheGuard.driverBlob(file), blob), "driver blob round-trip");

        byte[] corrupted = file.clone();
        corrupted[8] ^= 0x01; // modVersionHash byte
        check(!PipelineCacheGuard.isValid(corrupted, identity), "corrupted header rejected");

        byte[] badCrc = file.clone();
        badCrc[35] ^= 0x01;
        check(!PipelineCacheGuard.isValid(badCrc, identity), "CRC mismatch rejected");

        byte[] otherUuid = uuid.clone();
        otherUuid[0] ^= 0x01;
        check(!PipelineCacheGuard.isValid(file, new PipelineCacheGuard.Identity(
                0x12345678, 0x10DE, 0x2484, 0x1234, otherUuid)), "driver UUID guard");
    }
}
