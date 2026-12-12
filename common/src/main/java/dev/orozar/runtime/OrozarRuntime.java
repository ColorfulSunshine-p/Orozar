package dev.orozar.runtime;

import dev.orozar.compiler.CompilerFacade;
import dev.orozar.OrozarBootstrap;
import dev.orozar.compiler.cpu.CpuKernel;
import dev.orozar.compiler.cpu.CpuKernelFactory;
import dev.orozar.compiler.oir.OirProgram;
import dev.orozar.config.OrozarConfig;
import dev.orozar.runtime.diagnostics.F3Diagnostics;
import dev.orozar.runtime.parity.IntervalGuard;
import dev.orozar.runtime.scheduler.BatchScheduler;
import dev.orozar.runtime.vulkan.AdapterClass;
import dev.orozar.runtime.vulkan.VulkanComputeEngine;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Central runtime holder. The RandomState mixin hands a real vanilla
 * DensityFunction and CompileContext here; the CPU kernel is compiled
 * synchronously and Vulkan is warmed asynchronously (zero world-join stall).
 */
public final class OrozarRuntime {

    private static final OrozarRuntime INSTANCE = new OrozarRuntime();

    private final OrozarConfig config;
    private final IntervalGuard intervalGuard;
    private final VulkanComputeEngine engine;
    private final BatchScheduler scheduler;

    private final AtomicReference<OirProgram> program = new AtomicReference<>();
    private final AtomicReference<CpuKernel> kernel = new AtomicReference<>();
    private final AtomicReference<String> worldgenStatus = new AtomicReference<>("idle");

    private OrozarRuntime() {
        this.config = OrozarBootstrap.config();
        this.intervalGuard = new IntervalGuard(config.getZeroCrossEpsilon());
        this.engine = new VulkanComputeEngine(config, null, 41);
        this.scheduler = new BatchScheduler(config, engine, Math.max(128, config.getMaxBatchChunks() * 4));
    }

    public static OrozarRuntime get() {
        return INSTANCE;
    }

    /** Called once per RandomState construction with the real worldgen root. */
    public synchronized void installWorldgen(Object densityFunction, Object compileContext) {
        if (!config.isEnabled() || densityFunction == null) {
            worldgenStatus.set("disabled");
            return;
        }
        try {
            OirProgram compiled = CompilerFacade.compile(densityFunction);
            CpuKernel compiledKernel = CpuKernelFactory.get(compiled);
            scheduler.bindCpuFallback(compiled, compiledKernel,
                    CompilerFacade.vanillaNoise(compileContext, compiled));
            program.set(compiled);
            kernel.set(compiledKernel);
            worldgenStatus.set("CPU ready (" + compiled.summary() + ")");

            if (config.isAsyncPipelineWarmup()) {
                Thread warmup = new Thread(this::initializeVulkan, "orozar-vulkan-warmup");
                warmup.setDaemon(true);
                warmup.start();
            } else {
                initializeVulkan();
            }
        } catch (RuntimeException e) {
            worldgenStatus.set("compile failed: " + e.getMessage());
            OrozarBootstrap.LOG.log(System.Logger.Level.WARNING,
                    "[Orozar] Worldgen compilation failed, using vanilla: " + e.getMessage());
        }
    }

    private void initializeVulkan() {
        if (engine.isHealthy()) {
            return;
        }
        if (engine.initialize()) {
            worldgenStatus.set("Vulkan ready (" + engine.diagnostics() + ")");
            OrozarBootstrap.LOG.log(System.Logger.Level.INFO, "[Orozar] " + engine.diagnostics());
        } else {
            worldgenStatus.set("CPU only (Vulkan unavailable)");
        }
    }

    public boolean submitChunk(int x, int y, int z) {
        return scheduler.submit(x, y, z);
    }

    public int drainBatches(long nowMs) {
        return scheduler.drainReady(nowMs);
    }

    public IntervalGuard intervalGuard() {
        return intervalGuard;
    }

    public BatchScheduler scheduler() {
        return scheduler;
    }

    public VulkanComputeEngine engine() {
        return engine;
    }

    public OirProgram program() {
        return program.get();
    }

    public CpuKernel kernel() {
        return kernel.get();
    }

    public String status() {
        StringBuilder out = new StringBuilder("[Orozar] ")
                .append(worldgenStatus.get()).append('\n')
                .append("  backend: ").append(engine.isHealthy() ? "Vulkan 1.2" : CpuKernelFactory.activeTier()).append('\n')
                .append("  adapter: ").append(engine.isHealthy() && engine.device() != null
                        ? engine.device().adapterClass().badge() + " " + engine.device().selected().name()
                        : "CPU").append('\n')
                .append("  scheduler: ").append(scheduler.diagnostics()).append('\n')
                .append("  precision: ").append(config.getWorldgenMode()).append(" | ")
                .append(intervalGuard.diagnostics()).append('\n')
                .append("  deviceLostEvents: ").append(engine.deviceLostEvents());
        return out.toString();
    }

    public String telemetryLine() {
        AdapterClass adapter = engine.isHealthy() && engine.device() != null
                ? engine.device().adapterClass()
                : (CpuKernelFactory.vectorModulePresent() ? AdapterClass.CPU_SIMD : AdapterClass.CPU_SCALAR);
        String device = engine.isHealthy() && engine.device() != null
                ? engine.device().selected().name()
                : CpuKernelFactory.activeTier();
        String backend = engine.isHealthy() ? "VK" : "CPU";
        return F3Diagnostics.line("0.1.0", backend, adapter, device,
                config.getWorldgenMode().name(), scheduler.effectiveBatchChunks(),
                scheduler.emaDispatchMs(), 0, config.getMaxVramMb());
    }

    public void appendSystemReport(StringBuilder out) {
        F3Diagnostics.appendSystemReport(out,
                engine.isHealthy() ? "Vulkan 1.2 Compute (Isolated Logical VkDevice)" : "Java 25 CPU HiddenClass",
                engine.isHealthy() && engine.device() != null
                        ? engine.device().adapterClass() : AdapterClass.CPU_SCALAR,
                engine.isHealthy() && engine.device() != null ? engine.device().selected().name() : "CPU",
                false, "Sodium=false, YACL=false, DH=false, C2ME=false, spark=false",
                scheduler.diagnostics(), intervalGuard, engine.deviceLostEvents());
    }

    public void reload() {
        OrozarConfig reloaded = OrozarBootstrap.reload();
        OrozarBootstrap.LOG.log(System.Logger.Level.INFO, "[Orozar] reloaded: " + reloaded.summary());
    }

    public String setBackend(String mode) {
        String normalized = mode.toLowerCase();
        if (normalized.equals("auto") || normalized.equals("vulkan")) {
            initializeVulkan();
            return "backend=" + (engine.isHealthy() ? "vulkan" : "cpu (vulkan unavailable)");
        }
        if (normalized.equals("cpu") || normalized.equals("cpu_simd") || normalized.equals("cpu_scalar")) {
            engine.close();
            return "backend=" + normalized;
        }
        return "unknown backend: " + mode;
    }
}
