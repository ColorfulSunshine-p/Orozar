package dev.orozar.compiler.oir;

/**
 * A lowered noise leaf. Shifts are already expressed as OIR inputs, so the
 * backend only needs the vanilla {@code Noise} sampler obtained from
 * {@code DensityFunction.CompileContext.createNoiseSampler(holder)}.
 */
public record NoiseDesc(Object holder, double xzScale, double yScale) {

    public NoiseDesc {
        if (holder == null) {
            throw new IllegalArgumentException("noise holder must not be null");
        }
    }
}
