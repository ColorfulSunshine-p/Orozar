package dev.orozar.compiler.ast;

import java.util.List;
import java.util.Map;

/**
 * A loader-agnostic view of one vanilla {@code DensityFunction} node.
 *
 * <p>Vanilla 26.1+ density functions are records with official names, so the
 * extractor can read them reflectively without Orozar depending on Minecraft
 * types at compile time. {@code id} is a stable identity assigned during
 * traversal; {@code refTarget} is {@code >= 0} for a back-reference to an
 * already-visited node (caches and shared holders create DAGs, not trees).</p>
 */
public record AstNode(
        int id,
        int refTarget,
        String kind,
        Object source,
        List<AstNode> children,
        Map<String, Object> fields) {

    public AstNode {
        children = List.copyOf(children);
        fields = Map.copyOf(fields);
    }

    public static AstNode of(int id, String kind, Object source,
                             List<AstNode> children, Map<String, Object> fields) {
        return new AstNode(id, -1, kind, source, children, fields);
    }

    public static AstNode ref(int id, int target, Object source) {
        return new AstNode(id, target, "REF", source, List.of(), Map.of());
    }

    public boolean isRef() {
        return refTarget >= 0;
    }

    /** Human-readable form used in OIR hashes and diagnostics. */
    public String describe() {
        if (isRef()) {
            return "REF#" + refTarget;
        }
        return kind + fields + "[" + children.stream().map(AstNode::describe).reduce("", (a, b) -> a + "," + b) + "]";
    }
}
