package dev.orozar.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The complete {@code config/orozar.toml} schema (specification section 10).
 *
 * <p>Loading is deliberately forgiving: a missing, truncated or hand-edited
 * file never prevents startup — invalid values are clamped to their documented
 * ranges and the file is rewritten with all known keys and comments.</p>
 */
public final class OrozarConfig {

    public static final Path DEFAULT_PATH = Path.of("config", "orozar.toml");

    public enum Backend { AUTO, VULKAN, CPU_SIMD, CPU_SCALAR }

    public enum PrecisionMode { STRICT_PARITY, FAST_HYBRID }

    private boolean enabled = true;
    private Backend preferredBackend = Backend.AUTO;
    private boolean accelerateBiomesAndLocate = true;

    private String deviceSelector = "auto";
    private int maxVramMb = 48;
    private int maxBatchChunks = 48;
    private double targetDispatchMs = 6.0;
    private int coalesceWindowMicros = 650;
    private boolean asyncPipelineWarmup = true;
    private boolean autoRecoverDeviceLost = true;
    private boolean pipelineDiskCache = true;

    private boolean enableVectorSimd = true;

    private PrecisionMode worldgenMode = PrecisionMode.STRICT_PARITY;
    private PrecisionMode lodApiMode = PrecisionMode.FAST_HYBRID;
    private double zeroCrossEpsilon = 0.00025;

    private List<String> dimensionBlacklist = new ArrayList<>();
    private boolean exposeF3Overlay = true;

    private OrozarConfig() {
    }

    // ------------------------------------------------------------------
    // Load / save
    // ------------------------------------------------------------------

    public static OrozarConfig load(Path file) {
        OrozarConfig config = new OrozarConfig();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                config.apply(TomlFormat.instance().createParser().parse(reader));
            } catch (Exception e) {
                // Never let a bad config file stop worldgen (or the game) from booting.
                System.err.println("[Orozar] Failed to read " + file + ": " + e.getMessage());
            }
        }
        config.validate();
        try {
            config.write(file);
        } catch (IOException e) {
            System.err.println("[Orozar] Failed to write " + file + ": " + e.getMessage());
        }
        return config;
    }

    public void write(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            TomlFormat.instance().createWriter().write(toCommentedConfig(), writer);
        }
    }

    private void apply(CommentedConfig root) {
        CommentedConfig general = section(root, "general");
        enabled = bool(general, "enabled", enabled);
        preferredBackend = enumValue(general, "preferred_backend", Backend.class, preferredBackend);
        accelerateBiomesAndLocate = bool(general, "accelerate_biomes_and_locate", accelerateBiomesAndLocate);

        CommentedConfig vulkan = section(root, "vulkan");
        deviceSelector = string(vulkan, "device_selector", deviceSelector);
        maxVramMb = integer(vulkan, "max_vram_mb", maxVramMb);
        maxBatchChunks = integer(vulkan, "max_batch_chunks", maxBatchChunks);
        targetDispatchMs = decimal(vulkan, "target_dispatch_ms", targetDispatchMs);
        coalesceWindowMicros = integer(vulkan, "coalesce_window_micros", coalesceWindowMicros);
        asyncPipelineWarmup = bool(vulkan, "async_pipeline_warmup", asyncPipelineWarmup);
        autoRecoverDeviceLost = bool(vulkan, "auto_recover_device_lost", autoRecoverDeviceLost);
        pipelineDiskCache = bool(vulkan, "pipeline_disk_cache", pipelineDiskCache);

        CommentedConfig cpu = section(root, "cpu_fallback");
        enableVectorSimd = bool(cpu, "enable_vector_simd", enableVectorSimd);

        CommentedConfig precision = section(root, "precision");
        worldgenMode = enumValue(precision, "worldgen_mode", PrecisionMode.class, worldgenMode);
        lodApiMode = enumValue(precision, "lod_api_mode", PrecisionMode.class, lodApiMode);
        zeroCrossEpsilon = decimal(precision, "zero_cross_epsilon", zeroCrossEpsilon);

        CommentedConfig compatibility = section(root, "compatibility");
        dimensionBlacklist = stringList(compatibility, "dimension_blacklist", dimensionBlacklist);
        exposeF3Overlay = bool(compatibility, "expose_f3_overlay", exposeF3Overlay);
    }

    /** Clamps every numeric field to the range documented in the specification. */
    public void validate() {
        maxVramMb = clamp(maxVramMb, 16, 256);
        maxBatchChunks = clamp(maxBatchChunks, 2, 128);
        targetDispatchMs = clamp(targetDispatchMs, 1.0, 15.0);
        coalesceWindowMicros = clamp(coalesceWindowMicros, 100, 5000);
        zeroCrossEpsilon = clamp(zeroCrossEpsilon, 0.00005, 0.01);
        if (deviceSelector == null || deviceSelector.isBlank()) {
            deviceSelector = "auto";
        }
        if (dimensionBlacklist == null) {
            dimensionBlacklist = new ArrayList<>();
        }
    }

    private CommentedConfig toCommentedConfig() {
        CommentedConfig root = TomlFormat.instance().createConfig();

        CommentedConfig general = TomlFormat.instance().createConfig();
        general.set("enabled", enabled);
        general.setComment("enabled", "Master toggle; false bypasses Orozar cleanly to vanilla evaluation.");
        general.set("preferred_backend", preferredBackend.name());
        general.setComment("preferred_backend", "AUTO | VULKAN | CPU_SIMD | CPU_SCALAR");
        general.set("accelerate_biomes_and_locate", accelerateBiomesAndLocate);
        general.setComment("accelerate_biomes_and_locate", "Accelerates ChunkStatus.BIOMES and radial /locate searches.");
        root.set("general", general);

        CommentedConfig vulkan = TomlFormat.instance().createConfig();
        vulkan.set("device_selector", deviceSelector);
        vulkan.setComment("device_selector", "auto | index (\"0\") | name (\"RTX\")");
        vulkan.set("max_vram_mb", maxVramMb);
        vulkan.setComment("max_vram_mb", "Hard VMA cap in MiB (16..256).");
        vulkan.set("max_batch_chunks", maxBatchChunks);
        vulkan.setComment("max_batch_chunks", "Upper chunk ceiling per dispatch (2..128).");
        vulkan.set("target_dispatch_ms", targetDispatchMs);
        vulkan.setComment("target_dispatch_ms", "VkQueryPool EMA duration target in ms (1.0..15.0).");
        vulkan.set("coalesce_window_micros", coalesceWindowMicros);
        vulkan.setComment("coalesce_window_micros", "Max coalescing wait in microseconds (100..5000).");
        vulkan.set("async_pipeline_warmup", asyncPipelineWarmup);
        vulkan.setComment("async_pipeline_warmup", "CPU HiddenClass serves spawn chunks during background SPIR-V compilation.");
        vulkan.set("auto_recover_device_lost", autoRecoverDeviceLost);
        vulkan.setComment("auto_recover_device_lost", "Rescues in-flight chunks to CPU on VK_ERROR_DEVICE_LOST.");
        vulkan.set("pipeline_disk_cache", pipelineDiskCache);
        vulkan.setComment("pipeline_disk_cache", "UUID-validated VkPipelineCache in .orozar/cache/.");
        root.set("vulkan", vulkan);

        CommentedConfig cpu = TomlFormat.instance().createConfig();
        cpu.set("enable_vector_simd", enableVectorSimd);
        cpu.setComment("enable_vector_simd", "Uses jdk.incubator.vector only when the JVM module is present.");
        root.set("cpu_fallback", cpu);

        CommentedConfig precision = TomlFormat.instance().createConfig();
        precision.set("worldgen_mode", worldgenMode.name());
        precision.setComment("worldgen_mode", "STRICT_PARITY | FAST_HYBRID");
        precision.set("lod_api_mode", lodApiMode.name());
        precision.setComment("lod_api_mode", "FAST_HYBRID | STRICT_PARITY");
        precision.set("zero_cross_epsilon", zeroCrossEpsilon);
        precision.setComment("zero_cross_epsilon", "Epsilon band around density = 0 triggering fp64 repair.");
        root.set("precision", precision);

        CommentedConfig compatibility = TomlFormat.instance().createConfig();
        compatibility.set("dimension_blacklist", new ArrayList<>(dimensionBlacklist));
        compatibility.setComment("dimension_blacklist", "Dimension IDs forced onto vanilla DensityFunction evaluation.");
        compatibility.set("expose_f3_overlay", exposeF3Overlay);
        compatibility.setComment("expose_f3_overlay", "Hardware-classified single-line F3 telemetry.");
        root.set("compatibility", compatibility);

        return root;
    }

    // ------------------------------------------------------------------
    // Small, dependency-light TOML accessors
    // ------------------------------------------------------------------

    private static CommentedConfig section(CommentedConfig root, String key) {
        Object value = root.get(key);
        if (value instanceof CommentedConfig config) {
            return config;
        }
        CommentedConfig created = TomlFormat.instance().createConfig();
        root.set(key, created);
        return created;
    }

    private static boolean bool(CommentedConfig c, String key, boolean fallback) {
        Object v = c.get(key);
        return v instanceof Boolean b ? b : fallback;
    }

    private static String string(CommentedConfig c, String key, String fallback) {
        Object v = c.get(key);
        return v instanceof String s ? s : fallback;
    }

    private static int integer(CommentedConfig c, String key, int fallback) {
        Object v = c.get(key);
        return v instanceof Number n ? n.intValue() : fallback;
    }

    private static double decimal(CommentedConfig c, String key, double fallback) {
        Object v = c.get(key);
        return v instanceof Number n ? n.doubleValue() : fallback;
    }

    private static List<String> stringList(CommentedConfig c, String key, List<String> fallback) {
        Object v = c.get(key);
        if (!(v instanceof List<?> list)) {
            return new ArrayList<>(fallback);
        }
        List<String> result = new ArrayList<>();
        for (Object element : list) {
            if (element instanceof String s) {
                result.add(s);
            }
        }
        return result;
    }

    private static <E extends Enum<E>> E enumValue(CommentedConfig c, String key, Class<E> type, E fallback) {
        Object v = c.get(key);
        if (!(v instanceof String s)) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    // ------------------------------------------------------------------
    // Accessors
    // ------------------------------------------------------------------

    public boolean isEnabled() { return enabled; }
    public Backend getPreferredBackend() { return preferredBackend; }
    public boolean isAccelerateBiomesAndLocate() { return accelerateBiomesAndLocate; }
    public String getDeviceSelector() { return deviceSelector; }
    public int getMaxVramMb() { return maxVramMb; }
    public int getMaxBatchChunks() { return maxBatchChunks; }
    public double getTargetDispatchMs() { return targetDispatchMs; }
    public int getCoalesceWindowMicros() { return coalesceWindowMicros; }
    public boolean isAsyncPipelineWarmup() { return asyncPipelineWarmup; }
    public boolean isAutoRecoverDeviceLost() { return autoRecoverDeviceLost; }
    public boolean isPipelineDiskCache() { return pipelineDiskCache; }
    public boolean isEnableVectorSimd() { return enableVectorSimd; }
    public PrecisionMode getWorldgenMode() { return worldgenMode; }
    public PrecisionMode getLodApiMode() { return lodApiMode; }
    public double getZeroCrossEpsilon() { return zeroCrossEpsilon; }
    public List<String> getDimensionBlacklist() { return List.copyOf(dimensionBlacklist); }
    public boolean isExposeF3Overlay() { return exposeF3Overlay; }

    /** One-line summary used by the bootstrap log and, later, the F3 overlay. */
    public String summary() {
        return enabled
                ? preferredBackend + " | " + worldgenMode + " | batch<=" + maxBatchChunks + " | vram<=" + maxVramMb + "MB"
                : "DISABLED";
    }
}
