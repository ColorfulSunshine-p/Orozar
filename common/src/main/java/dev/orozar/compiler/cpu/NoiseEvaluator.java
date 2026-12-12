package dev.orozar.compiler.cpu;

/**
 * Noise leaf callback. The implementation wraps vanilla
 * {@code DensityFunction.CompileContext.createNoiseSampler(holder)} so the OIR
 * keeps bit-exact vanilla noise values while the surrounding arithmetic is
 * compiled to bytecode or SPIR-V.
 */
@FunctionalInterface
public interface NoiseEvaluator {

    double evaluate(int noiseId, double x, double y, double z);
}
