package dev.orozar.runtime.parity;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Multi-channel interval-arithmetic zero-crossing guard (spec section 8.2).
 *
 * <p>Cells whose propagated interval is strictly positive or negative are
 * provably sign-invariant and skip per-voxel checks. Only zero-straddling
 * cells fall back to exact vanilla fp64 voxel repair.</p>
 */
public final class IntervalGuard {

    private final double epsilon;
    private final AtomicLong skippedCells = new AtomicLong();
    private final AtomicLong ambiguousCells = new AtomicLong();
    private final AtomicLong repairedVoxels = new AtomicLong();

    public IntervalGuard(double epsilon) {
        if (epsilon < 0.0) {
            throw new IllegalArgumentException("epsilon must be non-negative");
        }
        this.epsilon = epsilon;
    }

    public boolean canSkip(Interval density) {
        return density.min() > epsilon || density.max() < -epsilon;
    }

    public boolean record(Interval density) {
        if (canSkip(density)) {
            skippedCells.incrementAndGet();
            return true;
        }
        ambiguousCells.incrementAndGet();
        return false;
    }

    public void recordRepair(int voxels) {
        repairedVoxels.addAndGet(voxels);
    }

    public double epsilon() {
        return epsilon;
    }

    public long skippedCells() {
        return skippedCells.get();
    }

    public long ambiguousCells() {
        return ambiguousCells.get();
    }

    public long repairedVoxels() {
        return repairedVoxels.get();
    }

    public double skipRate() {
        long total = skippedCells.get() + ambiguousCells.get();
        return total == 0 ? 0.0 : (double) skippedCells.get() / total;
    }

    public String diagnostics() {
        return String.format("IntervalSkip: %.1f%%, VoxelRepair: %d", skipRate() * 100.0, repairedVoxels.get());
    }

    public void reset() {
        skippedCells.set(0);
        ambiguousCells.set(0);
        repairedVoxels.set(0);
    }
}
