package dev.orozar.runtime.vulkan;

/** Hardware classification used for F3 telemetry and batch governance (section 11). */
public enum AdapterClass {
    DGPU("VRAM"),
    MAC_IGPU("UMA"),
    AMD_IGPU("UMA"),
    INTEL_IGPU("UMA"),
    VGPU("vVRAM"),
    CPU_SIMD("Off-Heap FFM"),
    CPU_SCALAR("Off-Heap FFM");

    private final String poolLabel;

    AdapterClass(String poolLabel) {
        this.poolLabel = poolLabel;
    }

    public String poolLabel() {
        return poolLabel;
    }

    public String badge() {
        return switch (this) {
            case DGPU -> "[dGPU]";
            case MAC_IGPU -> "[Mac-iGPU]";
            case AMD_IGPU -> "[AMD-iGPU]";
            case INTEL_IGPU -> "[Intel-iGPU]";
            case VGPU -> "[vGPU]";
            case CPU_SIMD -> "[CPU-SIMD]";
            case CPU_SCALAR -> "[CPU-Scalar]";
        };
    }

    /** VK_PHYSICAL_DEVICE_TYPE_* values plus PCI vendor IDs from the specification. */
    public static AdapterClass classify(int deviceType, int vendorId, int driverId) {
        boolean moltenVk = driverId == DRIVER_ID_MOLTENVK;
        if (moltenVk || vendorId == VENDOR_APPLE) {
            return MAC_IGPU;
        }
        return switch (deviceType) {
            case PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> DGPU;
            case PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> switch (vendorId) {
                case VENDOR_AMD -> AMD_IGPU;
                case VENDOR_INTEL -> INTEL_IGPU;
                default -> VGPU;
            };
            case PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU, PHYSICAL_DEVICE_TYPE_CPU -> VGPU;
            default -> DGPU;
        };
    }

    public static final int PHYSICAL_DEVICE_TYPE_OTHER = 1;
    public static final int PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU = 2;
    public static final int PHYSICAL_DEVICE_TYPE_DISCRETE_GPU = 3;
    public static final int PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU = 4;
    public static final int PHYSICAL_DEVICE_TYPE_CPU = 5;

    public static final int VENDOR_NVIDIA = 0x10DE;
    public static final int VENDOR_AMD = 0x1002;
    public static final int VENDOR_INTEL = 0x8086;
    public static final int VENDOR_APPLE = 0x106B;

    /** VK_DRIVER_ID_MOLTENVK from the Vulkan headers. */
    public static final int DRIVER_ID_MOLTENVK = 41;

    /** Batch ceiling suggested by the adapter profile when the config says AUTO. */
    public int defaultBatchCap() {
        return switch (this) {
            case INTEL_IGPU -> 16;
            case AMD_IGPU -> 24;
            case MAC_IGPU, DGPU -> 48;
            default -> 8;
        };
    }

    public double defaultDispatchTargetMs() {
        return switch (this) {
            case INTEL_IGPU -> 4.0;
            case AMD_IGPU, MAC_IGPU, DGPU -> 6.0;
            default -> 8.0;
        };
    }

    public boolean usesDekkerDs32() {
        return this == MAC_IGPU;
    }
}
