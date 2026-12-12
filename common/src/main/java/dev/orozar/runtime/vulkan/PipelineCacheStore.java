package dev.orozar.runtime.vulkan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;

/**
 * UUID-guarded on-disk VkPipelineCache store (spec section 9.1). Files under
 * {@code .orozar/cache/} are keyed by the OIR SHA-256 and validated with
 * {@link PipelineCacheGuard} before being handed to Vulkan.
 */
public final class PipelineCacheStore {

    public static final Path DIRECTORY = Path.of(".orozar", "cache");

    private PipelineCacheStore() {
    }

    public static Path fileFor(String oirHash) {
        return DIRECTORY.resolve(safeName(oirHash) + ".vkcache");
    }

    public static byte[] load(String oirHash, PipelineCacheGuard.Identity identity) {
        Path file = fileFor(oirHash);
        if (!Files.isRegularFile(file)) {
            return new byte[0];
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (!PipelineCacheGuard.isValid(bytes, identity)) {
                Files.deleteIfExists(file); // stale driver/UUID — never load it
                return new byte[0];
            }
            return PipelineCacheGuard.driverBlob(bytes);
        } catch (IOException ignored) {
            return new byte[0];
        }
    }

    public static boolean save(String oirHash, PipelineCacheGuard.Identity identity, byte[] driverBlob) {
        if (driverBlob == null || driverBlob.length == 0 || !identity.cacheUuidIsValid()) {
            return false;
        }
        try {
            Files.createDirectories(DIRECTORY);
            Files.write(fileFor(oirHash), PipelineCacheGuard.wrap(driverBlob, identity));
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String safeName(String value) {
        String hex = value == null ? "" : HexFormat.of().formatHex(value.getBytes());
        return hex.replaceAll("[^a-zA-Z0-9_-]", "_").substring(0, Math.min(hex.length(), 64));
    }
}
