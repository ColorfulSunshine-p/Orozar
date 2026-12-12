package dev.orozar;

import dev.orozar.config.OrozarConfig;

import java.nio.file.Path;

/**
 * Loader-agnostic bootstrap. Both Fabric and NeoForge entrypoints call
 * {@link #init()} exactly once; all engine subsystems hang off this holder.
 */
public final class OrozarBootstrap {

    public static final String MOD_ID = "orozar";
    public static final System.Logger LOG = System.getLogger("Orozar");

    private static volatile OrozarConfig config;
    private static volatile boolean initialized;

    private OrozarBootstrap() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        synchronized (OrozarBootstrap.class) {
            if (initialized) {
                return;
            }
            config = OrozarConfig.load(Path.of("config", "orozar.toml"));
            initialized = true;
            LOG.log(System.Logger.Level.INFO,
                    "[Orozar 0.1.0] Boot complete: " + config.summary() + " (0 required mods, unobfuscated MC 26.1+)");
        }
    }

    /** Forces a reload of config/orozar.toml (used by /orozar reload). */
    public static OrozarConfig reload() {
        config = OrozarConfig.load(Path.of("config", "orozar.toml"));
        LOG.log(System.Logger.Level.INFO, "[Orozar] Config reloaded: " + config.summary());
        return config;
    }

    public static OrozarConfig config() {
        init();
        return config;
    }

    public static boolean isInitialized() {
        return initialized;
    }
}
