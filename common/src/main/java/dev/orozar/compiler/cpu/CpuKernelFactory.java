package dev.orozar.compiler.cpu;

import dev.orozar.compiler.oir.OirProgram;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tier selection and per-program kernel cache. */
public final class CpuKernelFactory {

    private static final Map<String, CpuKernel> CACHE = new ConcurrentHashMap<>();

    private CpuKernelFactory() {
    }

    public static CpuKernel get(OirProgram program) {
        return CACHE.computeIfAbsent(program.hash(), key -> ScalarClassfileKernel.compile(program));
    }

    /**
     * True when {@code --add-modules=jdk.incubator.vector} was supplied. Orozar
     * never requires that flag; Tier 2 is the default flag-free path.
     */
    public static boolean vectorModulePresent() {
        return ModuleLayer.boot().findModule("jdk.incubator.vector").isPresent();
    }

    public static String activeTier() {
        return vectorModulePresent() ? "Tier1-VectorReady" : "Tier2-Scalar-4x";
    }

    public static int cachedKernels() {
        return CACHE.size();
    }

    public static void clear() {
        CACHE.clear();
    }
}
