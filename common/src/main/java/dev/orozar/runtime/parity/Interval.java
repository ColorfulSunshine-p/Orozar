package dev.orozar.runtime.parity;

/** Closed real interval [min, max] used for STRICT_PARITY sign propagation. */
public record Interval(double min, double max) {

    public static Interval point(double value) {
        return new Interval(value, value);
    }

    public Interval add(Interval other) {
        return new Interval(min + other.min, max + other.max);
    }

    public Interval add(double value) {
        return new Interval(min + value, max + value);
    }

    public Interval sub(Interval other) {
        return new Interval(min - other.max, max - other.min);
    }

    public Interval mul(Interval other) {
        double a = min * other.min;
        double b = min * other.max;
        double c = max * other.min;
        double d = max * other.max;
        return new Interval(Math.min(Math.min(a, b), Math.min(c, d)),
                Math.max(Math.max(a, b), Math.max(c, d)));
    }

    public Interval min(Interval other) {
        return new Interval(Math.min(min, other.min), Math.min(max, other.max));
    }

    public Interval max(Interval other) {
        return new Interval(Math.max(min, other.min), Math.max(max, other.max));
    }

    public Interval abs() {
        if (min >= 0.0) {
            return this;
        }
        if (max <= 0.0) {
            return new Interval(-max, -min);
        }
        return new Interval(0.0, Math.max(-min, max));
    }

    public Interval clamp(double low, double high) {
        return new Interval(Math.max(low, min), Math.min(high, max));
    }

    public boolean containsZero() {
        return min <= 0.0 && max >= 0.0;
    }
}
