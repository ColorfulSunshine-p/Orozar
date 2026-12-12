package dev.orozar.compiler.oir;

import java.util.List;

/**
 * One SSA instruction. {@code in} holds indices of producer instructions,
 * {@code k} holds inline constants, and {@code aux} identifies a spline/noise
 * descriptor in {@link OirProgram}. Value equality enables structural
 * hash-consing (global CSE).
 */
public record Instruction(
        Opcode op,
        List<Integer> in,
        List<Double> k,
        int aux,
        boolean hoisted) {

    public Instruction {
        in = List.copyOf(in);
        k = List.copyOf(k);
    }

    public static Instruction leaf(Opcode op) {
        return new Instruction(op, List.of(), List.of(), 0, false);
    }

    public static Instruction constant(double value) {
        return new Instruction(Opcode.CONST, List.of(), List.of(value), 0, false);
    }

    public static Instruction unary(Opcode op, int input) {
        return new Instruction(op, List.of(input), List.of(), 0, false);
    }

    public static Instruction binary(Opcode op, int left, int right) {
        return new Instruction(op, List.of(left, right), List.of(), 0, false);
    }

    public static Instruction ternary(Opcode op, int a, int b, int c) {
        return new Instruction(op, List.of(a, b, c), List.of(), 0, false);
    }

    public static Instruction indexed(Opcode op, int aux, int... inputs) {
        List<Integer> list = new java.util.ArrayList<>(inputs.length);
        for (int input : inputs) {
            list.add(input);
        }
        return new Instruction(op, list, List.of(), aux, false);
    }

    public static Instruction constants(Opcode op, double... values) {
        List<Double> list = new java.util.ArrayList<>(values.length);
        for (double value : values) {
            list.add(value);
        }
        return new Instruction(op, List.of(), list, 0, false);
    }

    public Instruction hoisted(boolean value) {
        return new Instruction(op, in, k, aux, value);
    }

    public double constant(int index, double fallback) {
        if (index < k.size()) {
            Double value = k.get(index);
            return value != null ? value : fallback;
        }
        return fallback;
    }

    public int input(int index) {
        return in.get(index);
    }

    @Override
    public String toString() {
        return op + (in.isEmpty() ? "" : in.toString()) + (k.isEmpty() ? "" : k.toString())
                + (aux != 0 ? "@" + aux : "") + (hoisted ? "^2d" : "");
    }
}
