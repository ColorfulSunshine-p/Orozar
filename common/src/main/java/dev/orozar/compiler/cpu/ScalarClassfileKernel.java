package dev.orozar.compiler.cpu;

import dev.orozar.compiler.oir.Instruction;
import dev.orozar.compiler.oir.OirOps;
import dev.orozar.compiler.oir.OirProgram;
import dev.orozar.compiler.oir.Opcode;

import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

import static java.lang.constant.ConstantDescs.CD_double;
import static java.lang.constant.ConstantDescs.CD_float;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;

/**
 * Tier 2 — flag-free Java 25 {@code java.lang.classfile} HiddenClass kernel.
 *
 * <p>No {@code jdk.incubator.vector}, no ASM, no {@code --add-modules}. The
 * whole OIR program is emitted as straight-line double arithmetic with
 * constant folding already applied by the middle-end; only noise, flattened
 * splines and vanilla-only nodes remain as calls.</p>
 */
public final class ScalarClassfileKernel {

    private static final ClassDesc NOISE = ClassDesc.of("dev.orozar.compiler.cpu.NoiseEvaluator");
    private static final ClassDesc PROGRAM = ClassDesc.of("dev.orozar.compiler.oir.OirProgram");
    private static final ClassDesc OPS = ClassDesc.of("dev.orozar.compiler.oir.OirOps");
    private static final ClassDesc MATH = ClassDesc.of("java.lang.Math");
    private static final ClassDesc DOUBLE_ARRAY = CD_double.arrayType();

    private static final MethodTypeDesc EVAL_TYPE = MethodTypeDesc.of(
            CD_double, CD_double, CD_double, CD_double, NOISE, PROGRAM, DOUBLE_ARRAY);
    private static final MethodTypeDesc D2D = MethodTypeDesc.of(CD_double, CD_double);
    private static final MethodTypeDesc D3D = MethodTypeDesc.of(CD_double, CD_double, CD_double);
    private static final MethodTypeDesc D5D = MethodTypeDesc.of(
            CD_double, CD_double, CD_double, CD_double, CD_double, CD_double);
    private static final MethodTypeDesc NOISE_CALL = MethodTypeDesc.of(
            CD_double, CD_int, CD_double, CD_double, CD_double);
    private static final MethodTypeDesc SPLINE_CALL = MethodTypeDesc.of(CD_float, CD_int, DOUBLE_ARRAY);
    private static final MethodTypeDesc OPAQUE_CALL = MethodTypeDesc.of(
            CD_double, CD_int, CD_double, CD_double, CD_double);
    private static final MethodTypeDesc BEARDIFIER_CALL = MethodTypeDesc.of(CD_double, CD_double, CD_double);

    /** Local slots: x=0, y=2, z=4, noise=6, program=7, scratch=8, results start at 9. */
    private static final int RESULT_BASE = 9;

    private ScalarClassfileKernel() {
    }

    public static CpuKernel compile(OirProgram program) {
        byte[] bytes = ClassFile.of().build(
                ClassDesc.of("dev.orozar.compiler.cpu.GeneratedOirKernel"),
                builder -> builder.withMethodBody("eval", EVAL_TYPE,
                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                        code -> emit(code, program)));

        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup().defineHiddenClass(bytes, true);
            MethodHandle handle = lookup.findStatic(lookup.lookupClass(), "eval",
                    MethodType.methodType(double.class, double.class, double.class, double.class,
                            NoiseEvaluator.class, OirProgram.class, double[].class));
            return new GeneratedKernel(handle);
        } catch (IllegalAccessException | NoSuchMethodException e) {
            throw new IllegalStateException("Failed to instantiate OIR HiddenClass kernel", e);
        }
    }

    private static void emit(CodeBuilder code, OirProgram program) {
        List<Instruction> instructions = program.instructions();
        for (int i = 0; i < instructions.size(); i++) {
            emitInstruction(code, instructions.get(i));
            code.dstore(slot(i));
        }
        code.dload(slot(program.resultIndex()));
        code.dreturn();
    }

    private static void emitInstruction(CodeBuilder code, Instruction ins) {
        switch (ins.op()) {
            case CONST -> code.loadConstant(ins.constant(0, 0.0));
            case X -> code.dload(0);
            case Y -> code.dload(2);
            case Z -> code.dload(4);
            case BEARDIFIER -> {
                code.aload(7);
                code.dload(0);
                code.dload(2);
                code.dload(4);
                code.invokevirtual(PROGRAM, "beardifier", BEARDIFIER_CALL);
            }
            case NOISE -> {
                code.aload(6);
                code.loadConstant(ins.aux());
                loadInput(code, ins, 0);
                loadInput(code, ins, 1);
                loadInput(code, ins, 2);
                code.invokeinterface(NOISE, "evaluate", NOISE_CALL);
            }
            case OPAQUE -> {
                code.aload(7);
                code.dload(0);
                code.dload(2);
                code.dload(4);
                code.loadConstant(ins.aux());
                code.invokevirtual(PROGRAM, "evaluateOpaque", OPAQUE_CALL);
            }
            case ADD, SUB, MUL, DIV, POW -> {
                loadInput(code, ins, 0);
                loadInput(code, ins, 1);
                switch (ins.op()) {
                    case ADD -> code.dadd();
                    case SUB -> code.dsub();
                    case MUL -> code.dmul();
                    case DIV -> code.ddiv();
                    case POW -> code.invokestatic(MATH, "pow", D2D);
                    default -> throw new AssertionError();
                }
            }
            case MIN, MAX -> {
                loadInput(code, ins, 0);
                loadInput(code, ins, 1);
                code.invokestatic(MATH, ins.op() == Opcode.MIN ? "min" : "max", D2D);
            }
            case ABS, SQRT, LOG, SIGN, SQUARE, CUBE, SQUEEZE,
                    HALF_NEGATIVE, QUARTER_NEGATIVE, RECIPROCAL, NEGATE -> {
                loadInput(code, ins, 0);
                switch (ins.op()) {
                    case ABS -> code.invokestatic(MATH, "abs", D2D);
                    case SQRT -> code.invokestatic(MATH, "sqrt", D2D);
                    case LOG -> code.invokestatic(MATH, "log", D2D);
                    case SIGN -> code.invokestatic(MATH, "signum", D2D);
                    case NEGATE -> code.dneg();
                    case SQUARE -> code.invokestatic(OPS, "square", D2D);
                    case CUBE -> code.invokestatic(OPS, "cube", D2D);
                    case SQUEEZE -> code.invokestatic(OPS, "squeeze", D2D);
                    case HALF_NEGATIVE -> code.invokestatic(OPS, "halfNegative", D2D);
                    case QUARTER_NEGATIVE -> code.invokestatic(OPS, "quarterNegative", D2D);
                    case RECIPROCAL -> {
                        code.loadConstant(1.0);
                        code.ddiv();
                    }
                    default -> throw new AssertionError();
                }
            }
            case CLAMP -> {
                loadInput(code, ins, 0);
                code.loadConstant(ins.constant(0, 0.0));
                code.loadConstant(ins.constant(1, 1.0));
                code.invokestatic(OPS, "clamp", D3D);
            }
            case LERP -> {
                // OirOps.lerp(a, b, t): OIR order is (alpha, first, second).
                loadInput(code, ins, 1);
                loadInput(code, ins, 2);
                loadInput(code, ins, 0);
                code.invokestatic(OPS, "lerp", D3D);
            }
            case RANGE_CHOICE -> {
                loadInput(code, ins, 0);
                code.loadConstant(ins.constant(0, 0.0));
                code.loadConstant(ins.constant(1, 1.0));
                loadInput(code, ins, 1);
                loadInput(code, ins, 2);
                code.invokestatic(OPS, "rangeChoice", D5D);
            }
            case SPLINE -> {
                code.aload(7);
                code.loadConstant(ins.aux());
                code.aload(8);
                for (int slot = 0; slot < ins.in().size(); slot++) {
                    code.aload(8);
                    code.loadConstant(slot);
                    loadInput(code, ins, slot);
                    code.dastore();
                }
                code.invokevirtual(PROGRAM, "sampleSpline", SPLINE_CALL);
                code.f2d();
            }
            case FMA -> {
                loadInput(code, ins, 0);
                loadInput(code, ins, 1);
                loadInput(code, ins, 2);
                code.invokestatic(OPS, "fma", D3D);
            }
            case SLICE_X, SLICE_Y, SLICE_Z, INTERPOLATED, CACHE, INTERVAL_SELECT -> loadInput(code, ins, 0);
            default -> code.loadConstant(0.0);
        }
    }

    private static void loadInput(CodeBuilder code, Instruction ins, int slot) {
        int source = slot < ins.in().size() ? ins.in().get(slot) : 0;
        code.dload(source >= 0 ? slot(source) : slot(0));
    }

    private static int slot(int instructionIndex) {
        return RESULT_BASE + instructionIndex * 2;
    }

    private record GeneratedKernel(MethodHandle handle) implements CpuKernel {

        @Override
        public double eval(double x, double y, double z,
                           NoiseEvaluator noise, OirProgram program, double[] scratch) {
            try {
                return (double) handle.invokeExact(x, y, z, noise, program, scratch);
            } catch (Throwable t) {
                throw new IllegalStateException("OIR kernel invocation failed", t);
            }
        }

        @Override
        public String tier() {
            return "Tier2-Scalar-4x";
        }
    }
}
