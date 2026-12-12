package dev.orozar.compiler.oir;

import dev.orozar.compiler.ast.AstExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * A flattened, non-recursive representation of a vanilla {@code CubicSpline}.
 *
 * <p>Vanilla nested {@code Multipoint} graphs are lowered into {@link Node}
 * trees whose leaves are either constants or slots in the OIR input vector.
 * This removes all virtual dispatch into vanilla classes from the hot loop and
 * lets the SPIR-V emitter turn a table into a small constant array.</p>
 */
public final class SplineTable {

    public sealed interface Node permits ConstantNode, CoordinateNode, MultipointNode {
    }

    public record ConstantNode(float value) implements Node {
    }

    /** Reads coordinate value {@code slot} from the gathered input vector. */
    public record CoordinateNode(int slot) implements Node {
    }

    public record MultipointNode(
            int coordinateSlot,
            float[] locations,
            float[] derivatives,
            Node[] values) implements Node {
    }

    private final Node root;
    private final int inputCount;

    public SplineTable(Node root, int inputCount) {
        this.root = root;
        this.inputCount = inputCount;
    }

    public Node root() {
        return root;
    }

    public int inputCount() {
        return inputCount;
    }

    /** Mirrors {@code CubicSpline.Multipoint.sample} including cubic Hermite tangents. */
    public float sample(double[] inputs) {
        return sample(root, inputs);
    }

    public static float sample(Node node, double[] inputs) {
        if (node instanceof ConstantNode constant) {
            return constant.value();
        }
        if (node instanceof CoordinateNode coordinate) {
            int slot = coordinate.slot();
            return slot >= 0 && slot < inputs.length ? (float) inputs[slot] : 0.0F;
        }
        MultipointNode multi = (MultipointNode) node;
        float[] locations = multi.locations();
        if (locations.length == 0) {
            return 0.0F;
        }

        float x = sample(new CoordinateNode(multi.coordinateSlot()), inputs);
        int i = intervalStart(locations, x);
        if (i < 0) {
            return sample(multi.values()[0], inputs);
        }
        if (i >= locations.length - 1) {
            return sample(multi.values()[locations.length - 1], inputs);
        }

        float lo = locations[i];
        float hi = locations[i + 1];
        float t = (x - lo) / (hi - lo);
        float s0 = sample(multi.values()[i], inputs);
        float s1 = sample(multi.values()[i + 1], inputs);
        float width = hi - lo;
        float m0 = multi.derivatives()[i] * width - (s1 - s0);
        float m1 = -multi.derivatives()[i + 1] * width - (s1 - s0);
        float linear = lerp(t, s0, s1);
        float curved = t * (1.0F - t) * lerp(t, m0, m1);
        return linear + curved;
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static int intervalStart(float[] locations, float x) {
        int result = -1;
        for (int i = 0; i < locations.length; i++) {
            if (locations[i] <= x) {
                result = i;
            } else {
                break;
            }
        }
        return result;
    }

    /**
     * Reflectively flattens a vanilla {@code CubicSpline}, registering every
     * coordinate DensityFunction as an OIR input via {@code slotConsumer}.
     */
    public static SplineTable flatten(Object spline,
                                      java.util.function.Function<Object, Integer> coordinateConsumer) {
        int[] counter = new int[1];
        Context context = new Context(coordinateConsumer, counter);
        Node root = context.node(spline);
        return new SplineTable(root, counter[0]);
    }

    private static final class Context {
        private final java.util.function.Function<Object, Integer> coordinateConsumer;
        private final int[] counter;

        private Context(java.util.function.Function<Object, Integer> coordinateConsumer, int[] counter) {
            this.coordinateConsumer = coordinateConsumer;
            this.counter = counter;
        }

        private Node node(Object spline) {
            if (spline == null) {
                return new ConstantNode(0.0F);
            }
            String simple = spline.getClass().getSimpleName();
            if (simple.contains("Constant")) {
                Object value = AstExtractor.read(spline, "value");
                return new ConstantNode(AstExtractor.number(value, 0.0F));
            }
            if (simple.contains("Multipoint")) {
                Object coordinate = AstExtractor.read(spline, "coordinate");
                int slot = coordinateSlot(coordinate);
                Object rawLocations = AstExtractor.read(spline, "locations");
                Object rawDerivatives = AstExtractor.read(spline, "derivatives");
                Object rawValues = AstExtractor.read(spline, "values");

                float[] locations = rawLocations instanceof float[] a ? a.clone() : new float[0];
                float[] derivatives = rawDerivatives instanceof float[] a ? a.clone() : new float[locations.length];
                List<Node> values = new ArrayList<>();
                if (rawValues instanceof List<?> list) {
                    for (Object child : list) {
                        values.add(node(child));
                    }
                }
                while (values.size() < locations.length) {
                    values.add(new ConstantNode(0.0F));
                }
                return new MultipointNode(slot, locations, derivatives, values.toArray(Node[]::new));
            }
            return new ConstantNode(0.0F);
        }

        private int coordinateSlot(Object coordinate) {
            if (coordinate == null) {
                return -1;
            }
            Object function = AstExtractor.read(coordinate, "function");
            if (function == null) {
                function = coordinate;
            }
            counter[0]++;
            Integer slot = coordinateConsumer.apply(function);
            // The consumer lowers the function into OIR and returns its index.
            return slot != null ? slot : -1;
        }
    }
}
