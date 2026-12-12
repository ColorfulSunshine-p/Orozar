package dev.orozar.compiler;

import dev.orozar.compiler.ast.AstNode;
import dev.orozar.compiler.cpu.CpuKernel;
import dev.orozar.compiler.cpu.CpuKernelFactory;
import dev.orozar.compiler.cpu.NoiseEvaluator;
import dev.orozar.compiler.oir.OirBuilder;
import dev.orozar.compiler.oir.OirInterpreter;
import dev.orozar.compiler.oir.OirOptimizer;
import dev.orozar.compiler.oir.OirProgram;
import dev.orozar.compiler.oir.SplineTable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OirPipelineTest {

    private static final NoiseEvaluator NO_NOISE = (id, x, y, z) -> 0.0;

    @Test
    void interpreterAndGeneratedKernelAgree() {
        // ((X * 2.0) + (-1.0)) * (Y + 3.0)
        AstNode x = AstNode.of(1, "X", null, List.of(), Map.of());
        AstNode two = AstNode.of(2, "CONST", null, List.of(), Map.of("value", 2.0));
        AstNode mul = AstNode.of(3, "MUL", null, List.of(x, two), Map.of());
        AstNode minusOne = AstNode.of(4, "CONST", null, List.of(), Map.of("value", -1.0));
        AstNode add = AstNode.of(5, "ADD", null, List.of(mul, minusOne), Map.of());
        AstNode y = AstNode.of(6, "Y", null, List.of(), Map.of());
        AstNode three = AstNode.of(7, "CONST", null, List.of(), Map.of("value", 3.0));
        AstNode yAdd = AstNode.of(8, "ADD", null, List.of(y, three), Map.of());
        AstNode root = AstNode.of(9, "MUL", null, List.of(add, yAdd), Map.of());

        OirProgram program = OirOptimizer.optimize(OirBuilder.build(root));
        CpuKernel kernel = CpuKernelFactory.get(program);
        double[] scratch = new double[8];

        for (double px : new double[]{-31.5, 0.0, 7.25, 1048576.0}) {
            for (double py : new double[]{-64.0, 0.0, 128.0}) {
                double expected = OirInterpreter.eval(program, px, py, 0.0, NO_NOISE, scratch);
                double actual = kernel.eval(px, py, 0.0, NO_NOISE, program, scratch);
                assertEquals(expected, actual, 1e-12, "kernel/interpreter mismatch at " + px + "," + py);
            }
        }
        assertEquals("Tier2-Scalar-4x", kernel.tier());
    }

    @Test
    void structuralCseCollapsesDuplicateSubtrees() {
        AstNode x = AstNode.of(1, "X", null, List.of(), Map.of());
        AstNode constant = AstNode.of(2, "CONST", null, List.of(), Map.of("value", 5.0));
        AstNode left = AstNode.of(3, "MUL", null, List.of(x, constant), Map.of());
        AstNode right = AstNode.of(4, "MUL", null, List.of(x, constant), Map.of());
        AstNode root = AstNode.of(5, "ADD", null, List.of(left, right), Map.of());

        OirProgram program = OirBuilder.build(root);
        // X, CONST, MUL, ADD — the duplicate MUL is hash-consed away.
        assertEquals(4, program.instructions().size());
    }

    @Test
    void splineTableUsesFlattenedHermiteSampling() {
        SplineTable.Node[] values = {
                new SplineTable.ConstantNode(0.0F),
                new SplineTable.ConstantNode(1.0F)
        };
        SplineTable table = new SplineTable(new SplineTable.MultipointNode(
                0, new float[]{0.0F, 1.0F}, new float[]{1.0F, -1.0F}, values), 1);

        assertEquals(0.5F, table.sample(new double[]{0.5}), 1e-6F);
        assertEquals(0.0F, table.sample(new double[]{0.0}), 1e-6F);
        assertEquals(1.0F, table.sample(new double[]{1.0}), 1e-6F);
    }

    @Test
    void hoisted2DSubtreeIsMarked() {
        AstNode x = AstNode.of(1, "X", null, List.of(), Map.of());
        AstNode z = AstNode.of(2, "Z", null, List.of(), Map.of());
        AstNode mul = AstNode.of(3, "MUL", null, List.of(x, z), Map.of());
        AstNode interpolated = AstNode.of(4, "INTERPOLATED", null, List.of(mul),
                Map.of("cellSizeXz", 4, "cellSizeY", 8));

        OirProgram program = OirOptimizer.optimize(OirBuilder.build(interpolated));
        assertTrue(program.hoisted().cardinality() >= 3,
                "X/Z-only subtree should be hoisted into the 2D column pass: " + program.summary());
    }
}
