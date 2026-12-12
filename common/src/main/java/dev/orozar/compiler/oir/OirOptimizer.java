package dev.orozar.compiler.oir;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Middle-end cleanup: refines the 2D-column hoist set by dataflow and removes
 * instructions not reachable from the root (dead code elimination).
 */
public final class OirOptimizer {

    private OirOptimizer() {
    }

    public static OirProgram optimize(OirProgram program) {
        List<Instruction> instructions = program.instructions();
        BitSet hoisted = program.hoisted();

        // Forward dataflow in SSA order: a value is column-pure when all of its
        // inputs are column-pure and the operation does not read block Y.
        for (int i = 0; i < instructions.size(); i++) {
            Instruction instruction = instructions.get(i);
            boolean pure = hoisted.get(i);
            if (!pure) {
                pure = !yDependent(instruction.op());
                for (int input : instruction.in()) {
                    if (input >= 0 && input < i && !hoisted.get(input)) {
                        pure = false;
                        break;
                    }
                }
            }
            if (pure) {
                hoisted.set(i);
            }
        }

        BitSet reachable = new BitSet(instructions.size());
        collect(program.resultIndex(), instructions, reachable);

        Map<Integer, Integer> remap = new HashMap<>();
        List<Instruction> kept = new ArrayList<>();
        BitSet keptHoisted = new BitSet();
        for (int i = 0; i < instructions.size(); i++) {
            if (!reachable.get(i)) {
                continue;
            }
            Instruction instruction = instructions.get(i);
            List<Integer> inputs = new ArrayList<>(instruction.in().size());
            for (int input : instruction.in()) {
                inputs.add(remap.getOrDefault(input, 0));
            }
            Instruction rewritten = new Instruction(
                    instruction.op(), inputs, instruction.k(), instruction.aux(), hoisted.get(i));
            remap.put(i, kept.size());
            kept.add(rewritten);
            if (hoisted.get(i)) {
                keptHoisted.set(kept.size() - 1);
            }
        }

        return new OirProgram(kept, program.splines(), program.noises(), program.opaqueNodes(),
                keptHoisted, program.nodes(), program.fingerprint() + "-opt");
    }

    private static boolean yDependent(Opcode op) {
        return switch (op) {
            case Y, NOISE, OPAQUE, SPLINE, BEARDIFIER, SLICE_Y, INTERPOLATED -> true;
            default -> false;
        };
    }

    private static void collect(int index, List<Instruction> instructions, BitSet reachable) {
        if (index < 0 || index >= instructions.size() || reachable.get(index)) {
            return;
        }
        reachable.set(index);
        for (int input : instructions.get(index).in()) {
            collect(input, instructions, reachable);
        }
    }
}
