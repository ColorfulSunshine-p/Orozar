package dev.orozar.runtime.vulkan;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;

import java.nio.LongBuffer;

/**
 * VkQueryPool timestamp pair around a compute dispatch. Feeds the EMA governor
 * with real GPU time (not just wall-clock CPU time).
 */
public final class GpuTimer implements AutoCloseable {

    private final VkDevice device;
    private final long pool;
    private final float timestampPeriodNs;
    private volatile double lastMs;

    public GpuTimer(VkDevice device, float timestampPeriodNs) {
        this.device = device;
        this.timestampPeriodNs = timestampPeriodNs > 0 ? timestampPeriodNs : 1.0F;
        MemoryStack stack = MemoryStack.stackPush();
        try {
            VkQueryPoolCreateInfo info = VkQueryPoolCreateInfo.calloc(stack);
            info.sType$Default();
            info.queryType(VK12.VK_QUERY_TYPE_TIMESTAMP);
            info.queryCount(2);
            LongBuffer result = stack.mallocLong(1);
            int status = VK12.vkCreateQueryPool(device, info, null, result);
            if (status != VK12.VK_SUCCESS) {
                throw new IllegalStateException("vkCreateQueryPool failed: " + status);
            }
            this.pool = result.get(0);
        } finally {
            stack.close();
        }
    }

    public void begin(VkCommandBuffer command) {
        VK12.vkCmdResetQueryPool(command, pool, 0, 2);
        VK12.vkCmdWriteTimestamp(command, VK12.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, pool, 0);
    }

    public void end(VkCommandBuffer command) {
        VK12.vkCmdWriteTimestamp(command, VK12.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, pool, 1);
    }

    /** Reads both timestamps after vkQueueWaitIdle and updates the cached duration. */
    public double readMs() {
        MemoryStack stack = MemoryStack.stackPush();
        try {
            LongBuffer values = stack.mallocLong(2);
            int status = VK12.vkGetQueryPoolResults(device, pool, 0, 2,
                    values, Long.BYTES * 2L,
                    VK12.VK_QUERY_RESULT_64_BIT | VK12.VK_QUERY_RESULT_WAIT_BIT);
            if (status == VK12.VK_SUCCESS) {
                long delta = Math.max(0L, values.get(1) - values.get(0));
                lastMs = delta * timestampPeriodNs / 1_000_000.0;
            }
            return lastMs;
        } finally {
            stack.close();
        }
    }

    public double lastMs() {
        return lastMs;
    }

    @Override
    public void close() {
        VK12.vkDestroyQueryPool(device, pool, null);
    }
}
