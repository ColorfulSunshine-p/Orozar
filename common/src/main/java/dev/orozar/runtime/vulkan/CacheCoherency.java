package dev.orozar.runtime.vulkan;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkMappedMemoryRange;

/** Explicit non-coherent mapped-memory flush/invalidate (spec section 5.2). */
public final class CacheCoherency {

    private CacheCoherency() {
    }

    public static void flush(VkDevice device, long memory, long offset, long size, long atomSize) {
        range(device, memory, offset, size, atomSize, true);
    }

    public static void invalidate(VkDevice device, long memory, long offset, long size, long atomSize) {
        range(device, memory, offset, size, atomSize, false);
    }

    private static void range(VkDevice device, long memory, long offset, long size,
                              long atomSize, boolean flush) {
        if (atomSize <= 0) {
            atomSize = 1;
        }
        long alignedOffset = (offset / atomSize) * atomSize;
        long alignedEnd = ((offset + size + atomSize - 1) / atomSize) * atomSize;
        MemoryStack stack = MemoryStack.stackPush();
        try {
            VkMappedMemoryRange range = VkMappedMemoryRange.calloc(stack);
            range.sType$Default();
            range.memory(memory);
            range.offset(alignedOffset);
            range.size(alignedEnd - alignedOffset);
            int result = flush
                    ? VK12.vkFlushMappedMemoryRanges(device, range)
                    : VK12.vkInvalidateMappedMemoryRanges(device, range);
            if (result != VK12.VK_SUCCESS) {
                throw new IllegalStateException("mapped memory range operation failed: " + result);
            }
        } finally {
            stack.close();
        }
    }
}
