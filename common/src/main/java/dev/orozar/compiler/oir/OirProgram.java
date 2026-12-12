package dev.orozar.compiler.oir;

import dev.orozar.compiler.ast.AstNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * A complete lowered program. Instructions are in topological (SSA) order;
 * the last instruction is the root value.
 */
public final class OirProgram {

    /** Escape hatch for vanilla-only nodes that cannot be lowered (Step 3). */
    @FunctionalInterface
    public interface OpaqueEvaluator {
        double eval(int id, double x, double y, double z);
    }

    private final List<Instruction> instructions;
    private final List<SplineTable> splines;
    private final List<NoiseDesc> noises;
    private final List<AstNode> opaqueNodes;
    private final BitSet hoisted;
    private final Map<Integer, AstNode> nodes;
    private final String fingerprint;

    private transient OpaqueEvaluator opaqueEvaluator = (id, x, y, z) -> 0.0;

    public OirProgram(List<Instruction> instructions,
                      List<SplineTable> splines,
                      List<NoiseDesc> noises,
                      List<AstNode> opaqueNodes,
                      BitSet hoisted,
                      Map<Integer, AstNode> nodes,
                      String fingerprint) {
        this.instructions = List.copyOf(instructions);
        this.splines = List.copyOf(splines);
        this.noises = List.copyOf(noises);
        this.opaqueNodes = List.copyOf(opaqueNodes);
        this.hoisted = (BitSet) hoisted.clone();
        this.nodes = Map.copyOf(nodes);
        this.fingerprint = fingerprint;
    }

    public List<Instruction> instructions() {
        return instructions;
    }

    public List<SplineTable> splines() {
        return splines;
    }

    public List<NoiseDesc> noises() {
        return noises;
    }

    public List<AstNode> opaqueNodes() {
        return opaqueNodes;
    }

    public Map<Integer, AstNode> nodes() {
        return nodes;
    }

    public BitSet hoisted() {
        return (BitSet) hoisted.clone();
    }

    public int resultIndex() {
        return instructions.size() - 1;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public void setOpaqueEvaluator(OpaqueEvaluator evaluator) {
        this.opaqueEvaluator = evaluator != null ? evaluator : (id, x, y, z) -> 0.0;
    }

    public float sampleSpline(int id, double[] inputs) {
        if (id < 0 || id >= splines.size()) {
            return 0.0F;
        }
        return splines.get(id).sample(inputs);
    }

    public double evaluateOpaque(int id, double x, double y, double z) {
        return opaqueEvaluator.eval(id, x, y, z);
    }

    public double beardifier(double x, double y, double z) {
        // Beardifier is injected by the NoiseChunk mixin in Step 4; default is neutral.
        return 0.0;
    }

    /** SHA-256 of the structural IR, used for the UUID-guarded pipeline cache. */
    public String hash() {
        StringBuilder text = new StringBuilder(fingerprint).append('\n');
        for (Instruction instruction : instructions) {
            text.append(instruction).append('\n');
        }
        for (SplineTable spline : splines) {
            text.append(spline.root()).append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public String summary() {
        int constants = 0;
        int noises = 0;
        for (Instruction instruction : instructions) {
            if (instruction.op() == Opcode.CONST) {
                constants++;
            }
            if (instruction.op() == Opcode.NOISE) {
                noises++;
            }
        }
        return instructions.size() + " instrs / " + constants + " consts / " + noises
                + " noises / " + splines.size() + " splines / " + hoisted.cardinality() + " hoisted2D";
    }

    /** Builder used by {@link OirBuilder}; kept here to avoid a mutable public API. */
    public static final class Assembly {
        public final List<Instruction> instructions = new ArrayList<>();
        public final List<SplineTable> splines = new ArrayList<>();
        public final List<NoiseDesc> noises = new ArrayList<>();
        public final List<AstNode> opaque = new ArrayList<>();
        public final BitSet hoisted = new BitSet();

        public OirProgram build(Map<Integer, AstNode> nodes) {
            return new OirProgram(instructions, splines, noises, opaque, hoisted, nodes, "orozar-oir-v1");
        }
    }
}
