package dev.orozar.compiler.oir;

/** Pure arithmetic helpers shared by the OIR interpreter and generated kernels. */
public final class OirOps {

    private OirOps() {
    }

    public static double halfNegative(double v) {
        return v < 0.0 ? 0.5 * v : v;
    }

    public static double quarterNegative(double v) {
        return v < 0.0 ? 0.25 * v : v;
    }

    public static double square(double v) {
        return v * v;
    }

    public static double cube(double v) {
        return v * v * v;
    }

    public static double squeeze(double v) {
        return v / (1.0 + Math.abs(v));
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static double fma(double a, double b, double c) {
        return Math.fma(a, b, c);
    }

    public static double rangeChoice(double input, double minInclusive, double maxExclusive,
                                     double whenInRange, double whenOutOfRange) {
        return input >= minInclusive && input < maxExclusive ? whenInRange : whenOutOfRange;
    }
}
