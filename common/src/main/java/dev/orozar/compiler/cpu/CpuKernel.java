package dev.orozar.compiler.cpu;

import dev.orozar.compiler.oir.OirProgram;

/**
 * Flag-free CPU kernel. Implementations are compiled HiddenClasses produced
 * by {@link ScalarClassfileKernel}; no {@code --add-modules} flag is required.
 */
public interface CpuKernel {

    double eval(double x, double y, double z,
                NoiseEvaluator noise, OirProgram program, double[] scratch);

    /** Default four-times unrolled batch loop (no JVM flags needed). */
    default void evalBatch(double[] coordinates, int count, double[] out,
                           NoiseEvaluator noise, OirProgram program, double[] scratch) {
        int i = 0;
        int limit = count - 3;
        for (; i < limit; i += 4) {
            int base = i * 3;
            out[i] = eval(coordinates[base], coordinates[base + 1], coordinates[base + 2], noise, program, scratch);
            out[i + 1] = eval(coordinates[base + 3], coordinates[base + 4], coordinates[base + 5], noise, program, scratch);
            out[i + 2] = eval(coordinates[base + 6], coordinates[base + 7], coordinates[base + 8], noise, program, scratch);
            out[i + 3] = eval(coordinates[base + 9], coordinates[base + 10], coordinates[base + 11], noise, program, scratch);
        }
        for (; i < count; i++) {
            int base = i * 3;
            out[i] = eval(coordinates[base], coordinates[base + 1], coordinates[base + 2], noise, program, scratch);
        }
    }

    String tier();

    default String describe() {
        return tier() + " (" + getClass().getSimpleName() + ")";
    }
}
