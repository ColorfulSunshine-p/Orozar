package dev.orozar.compiler;

import dev.orozar.compiler.ast.AstExtractor;
import dev.orozar.compiler.ast.AstNode;
import dev.orozar.compiler.cpu.CpuKernel;
import dev.orozar.compiler.cpu.CpuKernelFactory;
import dev.orozar.compiler.cpu.NoiseEvaluator;
import dev.orozar.compiler.oir.NoiseDesc;
import dev.orozar.compiler.oir.OirBuilder;
import dev.orozar.compiler.oir.OirOptimizer;
import dev.orozar.compiler.oir.OirProgram;

import java.lang.reflect.Method;
import java.util.Arrays;

/** Public entry point for the Step 2 compiler middle-end and CPU backends. */
public final class CompilerFacade {

    private CompilerFacade() {
    }

    /** Extracts, lowers, CSEs, hoists and DCEs a vanilla DensityFunction. */
    public static OirProgram compile(Object densityFunction) {
        AstNode root = AstExtractor.extract(densityFunction);
        return OirOptimizer.optimize(OirBuilder.build(root));
    }

    public static CpuKernel cpuKernel(OirProgram program) {
        return CpuKernelFactory.get(program);
    }

    /**
     * Binds OIR noise leaves to a vanilla {@code DensityFunction.CompileContext}.
     * The returned evaluator calls the same {@code Noise.get(x, y, z)} sampler
     * vanilla would use, preserving bit-exact noise values.
     */
    public static NoiseEvaluator vanillaNoise(Object compileContext, OirProgram program) {
        if (compileContext == null) {
            return (id, x, y, z) -> 0.0;
        }
        Method createSampler = findMethod(compileContext.getClass(), "createNoiseSampler");
        Method sample = findMethodByName(findInterface(compileContext.getClass(),
                "net.minecraft.world.level.levelgen.synth.Noise"), "get");

        Object[] samplers = new Object[program.noises().size()];
        return (id, x, y, z) -> {
            if (id < 0 || id >= samplers.length) {
                return 0.0;
            }
            try {
                if (samplers[id] == null) {
                    NoiseDesc desc = program.noises().get(id);
                    samplers[id] = createSampler.invoke(compileContext, desc.holder());
                }
                Object result = sample.invoke(samplers[id], x, y, z);
                return result instanceof Number number ? number.doubleValue() : 0.0;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Vanilla noise sampler invocation failed", e);
            }
        };
    }

    private static Method findMethod(Class<?> type, String name) {
        for (Class<?> iface : allInterfaces(type)) {
            for (Method method : iface.getMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == 1) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        throw new IllegalStateException("No method " + name + " on " + type.getName());
    }

    private static Class<?> findInterface(Class<?> type, String interfaceName) {
        for (Class<?> iface : allInterfaces(type)) {
            if (iface.getName().equals(interfaceName)) {
                return iface;
            }
        }
        try {
            return Class.forName(interfaceName, false, type.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Missing vanilla interface " + interfaceName, e);
        }
    }

    private static Method findMethodByName(Class<?> type, String name) {
        return Arrays.stream(type.getMethods())
                .filter(method -> method.getName().equals(name) && method.getParameterCount() == 3)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No 3-arg " + name + " on " + type));
    }

    private static java.util.List<Class<?>> allInterfaces(Class<?> type) {
        java.util.List<Class<?>> result = new java.util.ArrayList<>();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            result.addAll(Arrays.asList(current.getInterfaces()));
        }
        return result;
    }
}
