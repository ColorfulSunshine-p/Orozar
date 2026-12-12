package dev.orozar.runtime.vulkan;

/** Shared Vulkan result codes (break circular class references in the engine). */
final class VulkanConstants {

    static final int VK_SUCCESS = 0;
    static final int VK_ERROR_DEVICE_LOST = -4;

    private VulkanConstants() {
    }
}
