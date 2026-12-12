package dev.orozar.compiler.oir;

import dev.orozar.compiler.cpu.NoiseEvaluator;

import java.util.List;

/** Reference evaluator for the OIR (Tier 3 / verification path). */
public final class OirInterpreter {

    private OirInterpreter() {
    }

    public static double eval(OirProgram program, double x, double y, double z, NoiseEvaluator noise) {
        return eval(program, x, y, z, noise, new double[Math.max(8, program.splines().size() * 4)]);
    }

    public static double eval(OirProgram program, double x, double y, double z,
                              NoiseEvaluator noise, double[] scratch) {
        List<Instruction> instructions = program.instructions();
        double[] values = new double[instructions.size()];
        for (int i = 0; i < instructions.size(); i++) {
            values[i] = step(program, instructions.get(i), i, values, x, y, z, noise, scratch);
        }
        return values[program.resultIndex()];
    }

    private static double step(OirProgram program, Instruction ins, int index, double[] values,
                               double x, double y, double z, NoiseEvaluator noise, double[] scratch) {
        List<Integer> in = ins.in();
        switch (ins.op()) {
            case CONST:
                return ins.constant(0, 0.0);
            case X:
                return x;
            case Y:
                return y;
            case Z:
                return z;
            case BEARDIFIER:
                return program.beardifier(x, y, z);
            case NOISE:
                return noise.evaluate(ins.aux(), value(values, in, 0), value(values, in, 1), value(values, in, 2));
            case OPAQUE:
                return program.evaluateOpaque(ins.aux(), x, y, z);
            case ADD:
                return value(values, in, 0) + value(values, in, 1);
            case SUB:
                return value(values, in, 0) - value(values, in, 1);
            case MUL:
                return value(values, in, 0) * value(values, in, 1);
            case DIV:
                return value(values, in, 0) / value(values, in, 1);
            case MIN:
                return Math.min(value(values, in, 0), value(values, in, 1));
            case MAX:
                return Math.max(value(values, in, 0), value(values, in, 1));
            case POW:
                return Math.pow(value(values, in, 0), value(values, in, 1));
            case ABS:
                return Math.abs(value(values, in, 0));
            case SQUARE:
                return OirOps.square(value(values, in, 0));
            case CUBE:
                return OirOps.cube(value(values, in, 0));
            case SQRT:
                return Math.sqrt(value(values, in, 0));
            case HALF_NEGATIVE:
                return OirOps.halfNegative(value(values, in, 0));
            case QUARTER_NEGATIVE:
                return OirOps.quarterNegative(value(values, in, 0));
            case RECIPROCAL:
                return 1.0 / value(values, in, 0);
            case NEGATE:
                return -value(values, in, 0);
            case SQUEEZE:
                return OirOps.squeeze(value(values, in, 0));
            case LOG:
                return Math.log(value(values, in, 0));
            case SIGN:
                return Math.signum(value(values, in, 0));
            case CLAMP:
                return OirOps.clamp(value(values, in, 0), ins.constant(0, 0.0), ins.constant(1, 1.0));
            case LERP:
                return OirOps.lerp(value(values, in, 1), value(values, in, 2), value(values, in, 0));
            case RANGE_CHOICE:
                return OirOps.rangeChoice(value(values, in, 0), ins.constant(0, 0.0),
                        ins.constant(1, 1.0), value(values, in, 1), value(values, in, 2));
            case INTERVAL_SELECT:
            case SPLINE: {
                for (int slot = 0; slot < in.size() && slot < scratch.length; slot++) {
                    scratch[slot] = value(values, in, slot);
                }
                return program.sampleSpline(ins.aux(), scratch);
            }
            case SLICE_X:
            case SLICE_Y:
            case SLICE_Z:
            case INTERPOLATED:
            case CACHE:
            case FMA:
                return value(values, in, 0);
            default:
                return 0.0;
        }
    }

    private static double value(double[] values, List<Integer> inputs, int slot) {
        if (slot >= inputs.size()) {
            return 0.0;
        }
        int index = inputs.get(slot);
        return index >= 0 && index < values.length ? values[index] : 0.0;
    }
}
