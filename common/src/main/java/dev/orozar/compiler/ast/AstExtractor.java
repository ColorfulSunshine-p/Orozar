package dev.orozar.compiler.ast;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reflective DensityFunction AST extractor.
 *
 * <p>Minecraft 26.1+ ships unobfuscated records, so no mappings, no ASM and no
 * hard Minecraft compile-time dependency are needed. Orozar reads record
 * components by official name, classifies each node by its simple class name,
 * and produces a DAG of {@link AstNode}s. Memoization by object identity keeps
 * shared subtrees (and {@code CacheFunction} back-references) finite.</p>
 */
public final class AstExtractor {

    public static final String DF_INTERFACE =
            "net.minecraft.world.level.levelgen.densityfunction.DensityFunction";

    private int nextId = 1;
    private final IdentityHashMap<Object, Integer> seen = new IdentityHashMap<>();
    private final Map<Integer, AstNode> byId = new LinkedHashMap<>();

    private AstExtractor() {
    }

    public static AstNode extract(Object root) {
        AstExtractor extractor = new AstExtractor();
        AstNode node = extractor.visit(root);
        extractor.byId.put(node.id(), node);
        return node;
    }

    public static Map<Integer, AstNode> nodes(AstNode root) {
        AstExtractor extractor = new AstExtractor();
        extractor.collect(root);
        return Map.copyOf(extractor.byId);
    }

    private void collect(AstNode node) {
        if (byId.containsKey(node.id())) {
            return;
        }
        byId.put(node.id(), node);
        for (AstNode child : node.children()) {
            collect(child);
        }
    }

    private AstNode visit(Object value) {
        if (value == null) {
            return AstNode.of(nextId++, "NULL", null, List.of(), Map.of());
        }

        Integer previous = seen.get(value);
        if (previous != null) {
            return AstNode.ref(nextId++, previous, value);
        }

        int id = nextId++;
        seen.put(value, id);

        String kind = classify(value);
        List<AstNode> children = new ArrayList<>();
        Map<String, Object> fields = new LinkedHashMap<>();

        Class<?> type = value.getClass();
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                Object childValue = read(value, component.getName());
                fields.put(component.getName(), childValue);
                collectChildren(childValue, children);
            }
        } else if (value instanceof Enum<?> constant) {
            fields.put("constant", constant);
        } else if (value instanceof List<?> list) {
            for (Object element : list) {
                collectChildren(element, children);
            }
            fields.put("size", list.size());
        }

        return AstNode.of(id, kind, value, children, fields);
    }

    private void collectChildren(Object value, List<AstNode> children) {
        if (value == null) {
            return;
        }
        if (isDensityFunction(value)) {
            children.add(visit(value));
        } else if (value instanceof List<?> list) {
            for (Object element : list) {
                if (isDensityFunction(element)) {
                    children.add(visit(element));
                }
            }
        } else if (value instanceof Object[] array) {
            for (Object element : array) {
                if (isDensityFunction(element)) {
                    children.add(visit(element));
                }
            }
        }
    }

    /** Maps a vanilla node instance to its OIR-level kind. */
    private static String classify(Object node) {
        if (node instanceof Enum<?> constant) {
            return constant.name();
        }
        String simple = node.getClass().getSimpleName();
        // Nested sampler/helper records are not DSL nodes; unwrap their outer name.
        int dollar = simple.indexOf('$');
        if (dollar > 0) {
            simple = simple.substring(0, dollar);
        }
        return switch (simple) {
            case "ConstantFunction" -> "CONST";
            case "BinaryFunction" -> enumField(node, "type", "ADD");
            case "UnaryFunction" -> enumField(node, "input", "ABS", "type");
            case "ClampFunction" -> "CLAMP";
            case "LerpFunction" -> "LERP";
            case "PowFunction" -> "POW";
            case "RangeChoiceFunction" -> "RANGE_CHOICE";
            case "IntervalSelectFunction" -> "INTERVAL_SELECT";
            case "SplineFunction" -> "SPLINE";
            case "InterpolatedFunction" -> "INTERPOLATED";
            case "CacheFunction" -> "CACHE";
            case "BlendDensityFunction" -> "BLEND";
            case "FindTopSurfaceFunction" -> "TOP_SURFACE";
            case "SliceFunction" -> "SLICE";
            case "RoundFunction" -> "ROUND";
            case "NoiseFunction" -> "NOISE";
            case "ShiftNoiseFunction" -> "SHIFT_NOISE";
            case "GradientFunction" -> "GRADIENT";
            case "DistanceToPointFunction" -> "DISTANCE_TO_POINT";
            case "EndIslandFunction" -> "END_ISLAND";
            default -> simple;
        };
    }

    private static String enumField(Object node, String fallback, String... names) {
        for (String name : names) {
            Object value = read(node, name);
            if (value instanceof Enum<?> constant) {
                return constant.name();
            }
        }
        return fallback;
    }

    // ------------------------------------------------------------------
    // Reflection helpers (never touch obfuscated or third-party classes)
    // ------------------------------------------------------------------

    public static boolean isDensityFunction(Object value) {
        if (value == null) {
            return false;
        }
        Class<?> type = value.getClass();
        while (type != null) {
            for (Class<?> iface : type.getInterfaces()) {
                if (DF_INTERFACE.equals(iface.getName())) {
                    return true;
                }
                if (isDensityFunctionInterface(iface)) {
                    return true;
                }
            }
            type = type.getSuperclass();
        }
        return false;
    }

    private static boolean isDensityFunctionInterface(Class<?> iface) {
        for (Class<?> parent : iface.getInterfaces()) {
            if (DF_INTERFACE.equals(parent.getName()) || isDensityFunctionInterface(parent)) {
                return true;
            }
        }
        return false;
    }

    public static Object read(Object target, String name) {
        if (target == null) {
            return null;
        }
        Class<?> type = target.getClass();
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                if (component.getName().equals(name)) {
                    return invoke(component.getAccessor(), target);
                }
            }
        }
        try {
            Method method = type.getMethod(name);
            return invoke(method, target);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    /** Reads a declared field by official name (used for vanilla holder wiring). */
    public static Object readField(Object target, String name) {
        if (target == null) {
            return null;
        }
        try {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    public static Object holderValue(Object holder) {
        if (holder == null) {
            return null;
        }
        Object value = read(holder, "value");
        return value != null ? value : read(holder, "get");
    }

    public static String enumName(Object value) {
        return value instanceof Enum<?> constant ? constant.name() : String.valueOf(value);
    }

    public static float number(Object value, float fallback) {
        return value instanceof Number n ? n.floatValue() : fallback;
    }

    public static double decimal(Object value, double fallback) {
        return value instanceof Number n ? n.doubleValue() : fallback;
    }

    public static int integer(Object value, int fallback) {
        return value instanceof Number n ? n.intValue() : fallback;
    }

    private static Object invoke(Method method, Object target) {
        try {
            method.setAccessible(true);
            return method.invoke(target);
        } catch (IllegalAccessException | InvocationTargetException e) {
            return null;
        }
    }

    /** Convenience for diagnostics/tests: stable structural description. */
    public static String describe(Object root) {
        return extract(root).describe();
    }
}
