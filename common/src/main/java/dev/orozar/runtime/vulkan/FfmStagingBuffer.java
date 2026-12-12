package dev.orozar.runtime.vulkan;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * Zero-copy host staging allocation backed by Java 25 FFM. The GPU-side
 * SSBOs are VMA-allocated; this segment is the pinned CPU mirror read after
 * vkInvalidateMappedMemoryRanges.
 */
public final class FfmStagingBuffer implements AutoCloseable {

    private final Arena arena;
    private final MemorySegment segment;
    private final long bytes;

    public FfmStagingBuffer(long bytes) {
        if (bytes <= 0) {
            throw new IllegalArgumentException("buffer size must be positive");
        }
        this.arena = Arena.ofShared();
        this.segment = arena.allocate(bytes, 64);
        this.bytes = bytes;
    }

    public MemorySegment segment() {
        return segment;
    }

    public long address() {
        return segment.address();
    }

    public long bytes() {
        return bytes;
    }

    public void putFloat(long offset, float value) {
        segment.set(java.lang.foreign.ValueLayout.JAVA_FLOAT, offset, value);
    }

    public float getFloat(long offset) {
        return segment.get(java.lang.foreign.ValueLayout.JAVA_FLOAT, offset);
    }

    @Override
    public void close() {
        arena.close();
    }
}
