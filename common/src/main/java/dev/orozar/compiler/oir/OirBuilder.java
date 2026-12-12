package dev.orozar.compiler.oir;

import dev.orozar.compiler.ast.AstExtractor;
import dev.orozar.compiler.ast.AstNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lowers a DensityFunction AST into SSA OIR with structural hash-consing
 * (global CSE) as instructions are emitted.
 */
public final class OirBuilder {

    private final OirProgram.Assembly assembly = new OirProgram.Assembly();
    private final Map<Instruction, Integer> cse = new HashMap<>();
    private final Map<AstNode, Integer> nodeIndex = new IdentityHashMap<>();
    private final Map<Object, Integer> objectIndex = new IdentityHashMap<>();
    private final Set<AstNode> inProgress = Collections.newSetFromMap(new IdentityHashMap<>());
    private Map<Integer, AstNode> nodesById = Map.of();

    private OirBuilder() {
    }

    public static OirProgram build(AstNode root) {
        OirBuilder builder = new OirBuilder();
        builder.nodesById = AstExtractor.nodes(root);
        builder.lower(root);
        return builder.assembly.build(builder.nodesById);
    }

    // ------------------------------------------------------------------
    // Emission
    // ------------------------------------------------------------------

    private int emit(Instruction instruction) {
        Integer existing = cse.get(instruction);
        if (existing != null) {
            if (instruction.hoisted()) {
                assembly.hoisted.set(existing);
            }
            return existing;
        }
        int index = assembly.instructions.size();
        assembly.instructions.add(instruction);
        cse.put(instruction, index);
        if (instruction.hoisted()) {
            assembly.hoisted.set(index);
        }
        return index;
    }

    private int leaf(Opcode op) {
        return emit(Instruction.leaf(op));
    }

    private int constant(double value) {
        return emit(Instruction.constant(value));
    }

    private int unary(Opcode op, int input) {
        return emit(Instruction.unary(op, input));
    }

    private int binary(Opcode op, int left, int right) {
        return emit(Instruction.binary(op, left, right));
    }

    private int scaled(int coordinate, double scale) {
        return binary(Opcode.MUL, coordinate, constant(scale));
    }

    private int opaque(AstNode node) {
        int id = assembly.opaque.size();
        assembly.opaque.add(node);
        return emit(Instruction.indexed(Opcode.OPAQUE, id));
    }

    // ------------------------------------------------------------------
    // Lowering
    // ------------------------------------------------------------------

    private int lower(AstNode node) {
        if (node.isRef()) {
            AstNode target = nodesById.get(node.refTarget());
            return target == null || target == node ? constant(0.0) : lower(target);
        }
        Integer memo = nodeIndex.get(node);
        if (memo != null) {
            return memo;
        }
        if (!inProgress.add(node)) {
            // Cyclic cache holder: vanilla would memoize this cell; neutral is safe
            // as the parity guard repairs any resulting zero crossing.
            return constant(0.0);
        }
        int result = lowerNew(node);
        inProgress.remove(node);
        nodeIndex.put(node, result);
        return result;
    }

    /** Lowers a bare vanilla object (e.g. a spline coordinate function). */
    private int lowerObject(Object function) {
        if (function == null) {
            return constant(0.0);
        }
        Integer memo = objectIndex.get(function);
        if (memo != null) {
            return memo;
        }
        int result = lower(AstExtractor.extract(function));
        objectIndex.put(function, result);
        return result;
    }

    private int lowerNew(AstNode node) {
        switch (node.kind()) {
            case "CONST":
                return constant(AstExtractor.decimal(node.fields().get("value"), 0.0));
            case "X":
                return leaf(Opcode.X);
            case "Y":
                return leaf(Opcode.Y);
            case "Z":
                return leaf(Opcode.Z);
            case "BEARDIFIER":
                return leaf(Opcode.BEARDIFIER);
            case "NULL":
                return constant(0.0);
            case "CACHE":
                return node.children().isEmpty() ? constant(0.0) : lower(node.children().get(0));
            case "INTERPOLATED": {
                int value = node.children().isEmpty() ? constant(0.0) : lower(node.children().get(0));
                // Interpolation cell corners have no Y dependence: mark them for the
                // Stage-1 2D column pre-pass (OirOptimizer refines the boundary).
                assembly.hoisted.set(value);
                return value;
            }
            case "SLICE": {
                int input = child(node, 0);
                String axis = AstExtractor.enumName(node.fields().get("axis"));
                return unary(switch (axis) {
                    case "X" -> Opcode.SLICE_X;
                    case "Y" -> Opcode.SLICE_Y;
                    default -> Opcode.SLICE_Z;
                }, input);
            }
            case "ADD":
                return binary(Opcode.ADD, child(node, 0), child(node, 1));
            case "SUB":
                return binary(Opcode.SUB, child(node, 0), child(node, 1));
            case "MUL":
                return binary(Opcode.MUL, child(node, 0), child(node, 1));
            case "DIV":
                return binary(Opcode.DIV, child(node, 0), child(node, 1));
            case "MIN":
                return binary(Opcode.MIN, child(node, 0), child(node, 1));
            case "MAX":
                return binary(Opcode.MAX, child(node, 0), child(node, 1));
            case "POW":
                return binary(Opcode.POW, child(node, 0), child(node, 1));
            case "ABS":
                return unary(Opcode.ABS, child(node, 0));
            case "SQUARE":
                return unary(Opcode.SQUARE, child(node, 0));
            case "CUBE":
                return unary(Opcode.CUBE, child(node, 0));
            case "SQRT":
                return unary(Opcode.SQRT, child(node, 0));
            case "HALF_NEGATIVE":
                return unary(Opcode.HALF_NEGATIVE, child(node, 0));
            case "QUARTER_NEGATIVE":
                return unary(Opcode.QUARTER_NEGATIVE, child(node, 0));
            case "RECIPROCAL":
                return unary(Opcode.RECIPROCAL, child(node, 0));
            case "NEGATE":
                return unary(Opcode.NEGATE, child(node, 0));
            case "SQUEEZE":
                return unary(Opcode.SQUEEZE, child(node, 0));
            case "LOG":
                return unary(Opcode.LOG, child(node, 0));
            case "SIGN":
                return unary(Opcode.SIGN, child(node, 0));
            case "CLAMP": {
                int input = child(node, 0);
                List<Double> k = List.of(
                        (double) AstExtractor.number(node.fields().get("min"), -1.0F),
                        (double) AstExtractor.number(node.fields().get("max"), 1.0F));
                return emit(new Instruction(Opcode.CLAMP, List.of(input), k, 0, false));
            }
            case "LERP": {
                return emit(Instruction.ternary(Opcode.LERP,
                        child(node, 0), child(node, 1), child(node, 2)));
            }
            case "RANGE_CHOICE": {
                List<Double> k = List.of(
                        (double) AstExtractor.number(node.fields().get("minInclusive"), 0.0F),
                        (double) AstExtractor.number(node.fields().get("maxExclusive"), 1.0F));
                return emit(new Instruction(Opcode.RANGE_CHOICE,
                        List.of(child(node, 0), child(node, 1), child(node, 2)), k, 0, false));
            }
            case "SPLINE":
                return lowerSpline(node);
            case "NOISE":
                return lowerNoise(node);
            case "BLEND":
                return child(node, 0);
            default:
                return opaque(node);
        }
    }

    private int lowerSpline(AstNode node) {
        List<Integer> inputs = new ArrayList<>();
        SplineTable table = SplineTable.flatten(node.fields().get("spline"), function -> {
            int index = lowerObject(function);
            inputs.add(index);
            return inputs.size() - 1;
        });

        int id = assembly.splines.size();
        assembly.splines.add(table);
        int[] args = new int[inputs.size()];
        for (int i = 0; i < args.length; i++) {
            args[i] = Math.max(inputs.get(i), 0);
        }
        return emit(Instruction.indexed(Opcode.SPLINE, id, args));
    }

    private int lowerNoise(AstNode node) {
        Object holder = AstExtractor.read(node.fields().get("noise"), "holder");
        if (holder == null) {
            holder = node.fields().get("noise");
        }
        double xzScale = AstExtractor.decimal(node.fields().get("xzScale"), 1.0);
        double yScale = AstExtractor.decimal(node.fields().get("yScale"), 1.0);

        int sx = scaled(leaf(Opcode.X), xzScale);
        int sy = scaled(leaf(Opcode.Y), yScale);
        int sz = scaled(leaf(Opcode.Z), xzScale);

        if (node.children().size() >= 3) {
            sx = binary(Opcode.ADD, sx, lower(node.children().get(0)));
            sy = binary(Opcode.ADD, sy, lower(node.children().get(1)));
            sz = binary(Opcode.ADD, sz, lower(node.children().get(2)));
        }

        int id = assembly.noises.size();
        assembly.noises.add(new NoiseDesc(holder == null ? node : holder, xzScale, yScale));
        return emit(Instruction.indexed(Opcode.NOISE, id, sx, sy, sz));
    }

    private int child(AstNode node, int index) {
        return index < node.children().size() ? lower(node.children().get(index)) : constant(0.0);
    }
}
