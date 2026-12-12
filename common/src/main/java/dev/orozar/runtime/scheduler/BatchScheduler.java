package dev.orozar.runtime.scheduler;

import dev.orozar.compiler.cpu.CpuKernel;
import dev.orozar.compiler.cpu.NoiseEvaluator;
import dev.orozar.compiler.oir.OirProgram;
import dev.orozar.config.OrozarConfig;
import dev.orozar.runtime.vulkan.VulkanComputeEngine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Async dispatch loop. Workers only enqueue; the owning thread drains batches
 * once {@code effectiveBatchChunks} accumulate or the coalescing window expires.
 * A VkQueryPool-style EMA governor scales batch size to stay far below TDR.
 */
public final class BatchScheduler {

    /** One chunk sample request from a worldgen worker. */
    public record ChunkTask(int blockX, int blockY, int blockZ) {
    }

    private final MpscRingQueue<ChunkTask> queue;
    private final VulkanComputeEngine vulkan;
    private final OrozarConfig config;
    private final AtomicLong gpuBatches = new AtomicLong();
    private final AtomicLong cpuBatches = new AtomicLong();
    private final AtomicLong rescuedChunks = new AtomicLong();

    private CpuKernel cpuKernel;
    private OirProgram program;
    private NoiseEvaluator noise;
    private volatile double emaDispatchMs;
    private volatile int effectiveBatchChunks;
    private volatile long lastDrainMs;

    public BatchScheduler(OrozarConfig config, VulkanComputeEngine vulkan, int queueCapacity) {
        this.config = config;
        this.vulkan = vulkan;
        this.queue = new MpscRingQueue<>(queueCapacity);
        this.effectiveBatchChunks = Math.max(2, config.getMaxBatchChunks());
        this.emaDispatchMs = config.getTargetDispatchMs();
    }

    public boolean submit(ChunkTask task) {
        return queue.offer(task);
    }

    public boolean submit(int blockX, int blockY, int blockZ) {
        return submit(new ChunkTask(blockX, blockY, blockZ));
    }

    /** Drains at most {@code max} tasks. Returns the number evaluated. */
    public int drain(int max) {
        List<ChunkTask> batch = new ArrayList<>(Math.min(max, effectiveBatchChunks));
        for (int i = 0; i < max && batch.size() < effectiveBatchChunks; i++) {
            ChunkTask task = queue.poll();
            if (task == null) {
                break;
            }
            batch.add(task);
        }
        if (batch.isEmpty()) {
            return 0;
        }
        long start = System.nanoTime();
        boolean gpu = vulkan != null && vulkan.dispatch(batch.size());
        if (gpu) {
            gpuBatches.incrementAndGet();
        } else {
            rescuedChunks.addAndGet(batch.size());
            cpuBatches.incrementAndGet();
            evaluateOnCpu(batch);
        }
        double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
        updateEma(elapsedMs);
        lastDrainMs = System.currentTimeMillis();
        return batch.size();
    }

    public int drainReady(long nowMs) {
        boolean windowExpired = nowMs - lastDrainMs >= config.getCoalesceWindowMicros() / 1000L;
        if (queue.size() < effectiveBatchChunks && !windowExpired) {
            return 0;
        }
        return drain(effectiveBatchChunks);
    }

    private void evaluateOnCpu(List<ChunkTask> batch) {
        if (cpuKernel == null || program == null || noise == null) {
            return;
        }
        double[] coordinates = new double[batch.size() * 3];
        double[] out = new double[batch.size()];
        for (int i = 0; i < batch.size(); i++) {
            ChunkTask task = batch.get(i);
            coordinates[i * 3] = task.blockX();
            coordinates[i * 3 + 1] = task.blockY();
            coordinates[i * 3 + 2] = task.blockZ();
        }
        cpuKernel.evalBatch(coordinates, batch.size(), out, noise, program, new double[16]);
    }

    private void updateEma(double elapsedMs) {
        double alpha = 0.2;
        emaDispatchMs = emaDispatchMs * (1.0 - alpha) + elapsedMs * alpha;
        if (emaDispatchMs > config.getTargetDispatchMs()) {
            effectiveBatchChunks = Math.max(2, effectiveBatchChunks - 1);
        } else if (emaDispatchMs < config.getTargetDispatchMs() * 0.7) {
            effectiveBatchChunks = Math.min(config.getMaxBatchChunks(), effectiveBatchChunks + 1);
        }
    }

    public void bindCpuFallback(OirProgram program, CpuKernel kernel, NoiseEvaluator noise) {
        this.program = program;
        this.cpuKernel = kernel;
        this.noise = noise;
    }

    public int pending() {
        return queue.size();
    }

    public double emaDispatchMs() {
        return emaDispatchMs;
    }

    public int effectiveBatchChunks() {
        return effectiveBatchChunks;
    }

    public long gpuBatches() {
        return gpuBatches.get();
    }

    public long cpuBatches() {
        return cpuBatches.get();
    }

    public long rescuedChunks() {
        return rescuedChunks.get();
    }

    public String diagnostics() {
        return "pending=" + pending() + " | batch=" + effectiveBatchChunks
                + " | EMA=" + String.format("%.2f", emaDispatchMs) + "ms"
                + " | GPU=" + gpuBatches.get() + " | CPU=" + cpuBatches.get()
                + " | rescued=" + rescuedChunks.get();
    }
}
