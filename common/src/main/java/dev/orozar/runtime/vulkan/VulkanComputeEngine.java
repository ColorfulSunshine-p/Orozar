package dev.orozar.runtime.vulkan;

import dev.orozar.config.OrozarConfig;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Supervisor around the isolated logical device. Owns device-lost recovery:
 * in-flight chunks are reported to the caller (which rescues them onto the CPU
 * HiddenClass) before a clean off-thread recreation is attempted.
 */
public final class VulkanComputeEngine {

    private final AtomicReference<VulkanComputeDevice> device = new AtomicReference<>();
    private final AtomicLong deviceLostEvents = new AtomicLong();
    private final AtomicLong dispatches = new AtomicLong();
    private final OrozarConfig config;
    private final byte[] targetUuid;
    private final int hoistedValues;
    private volatile long lastRecoverAttemptMs;

    public VulkanComputeEngine(OrozarConfig config, byte[] targetUuid, int hoistedValues) {
        this.config = config;
        this.targetUuid = targetUuid == null ? null : targetUuid.clone();
        this.hoistedValues = hoistedValues;
    }

    public boolean initialize() {
        if (device.get() != null) {
            return true;
        }
        try {
            VulkanComputeDevice created = VulkanComputeDevice.tryCreate(
                    targetUuid, config.getDeviceSelector(), hoistedValues,
                    config.getMaxBatchChunks(), config.getMaxVramMb());
            device.set(created);
            return true;
        } catch (RuntimeException e) {
            System.err.println("[Orozar] Vulkan initialization skipped: " + e.getMessage());
            return false;
        }
    }

    /** Returns false when the caller must run the CPU fallback for this batch. */
    public boolean dispatch(int chunks) {
        VulkanComputeDevice current = device.get();
        if (current == null || !current.isHealthy()) {
            return false;
        }
        try {
            current.dispatch(chunks);
            dispatches.incrementAndGet();
            return true;
        } catch (DeviceLostException e) {
            deviceLostEvents.incrementAndGet();
            device.set(null);
            current.close();
            return false;
        }
    }

    public boolean tryRecover(long nowMs) {
        if (device.get() != null) {
            return true;
        }
        if (nowMs - lastRecoverAttemptMs < 3000L) {
            return false;
        }
        lastRecoverAttemptMs = nowMs;
        return initialize();
    }

    public boolean isHealthy() {
        VulkanComputeDevice current = device.get();
        return current != null && current.isHealthy();
    }

    public VulkanComputeDevice device() {
        return device.get();
    }

    public long deviceLostEvents() {
        return deviceLostEvents.get();
    }

    public long dispatches() {
        return dispatches.get();
    }

    public String diagnostics() {
        VulkanComputeDevice current = device.get();
        if (current == null) {
            return "VULKAN=unavailable | DeviceLostEvents=" + deviceLostEvents.get();
        }
        return current.adapterClass().badge() + " " + current.selected().name()
                + " | " + current.hoistedStride() + " odd-stride | "
                + WorkgroupGeometry.describe(hoistedValues)
                + " | dispatches=" + dispatches.get()
                + " | DeviceLostEvents=" + deviceLostEvents.get();
    }

    public void close() {
        VulkanComputeDevice current = device.getAndSet(null);
        if (current != null) {
            current.close();
        }
    }
}
