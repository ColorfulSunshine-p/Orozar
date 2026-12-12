package dev.orozar.compiler.oir;

/** Instruction set of Orozar IR (OIR), the SSA middle-end shared by all backends. */
public enum Opcode {
    // Leaves
    CONST, X, Y, Z, BEARDIFIER, NOISE, OPAQUE,

    // Binary / unary arithmetic
    ADD, SUB, MUL, DIV, MIN, MAX, POW,
    ABS, SQUARE, CUBE, SQRT, HALF_NEGATIVE, QUARTER_NEGATIVE,
    RECIPROCAL, NEGATE, SQUEEZE, LOG, SIGN,

    // Selection / interpolation
    CLAMP, LERP, RANGE_CHOICE, INTERVAL_SELECT, SPLINE,

    // Coordinate projection / hoisting
    SLICE_X, SLICE_Y, SLICE_Z, INTERPOLATED, CACHE, FMA;

    public boolean isBinary() {
        return switch (this) {
            case ADD, SUB, MUL, DIV, MIN, MAX, POW -> true;
            default -> false;
        };
    }

    public boolean isUnary() {
        return switch (this) {
            case ABS, SQUARE, CUBE, SQRT, HALF_NEGATIVE, QUARTER_NEGATIVE,
                    RECIPROCAL, NEGATE, SQUEEZE, LOG, SIGN -> true;
            default -> false;
        };
    }

    /** True for nodes whose value depends only on horizontal coordinates. */
    public boolean isColumnPure() {
        return this == X || this == Z || this == SLICE_X || this == SLICE_Z;
    }
}
