package dev.orozar.neoforge;

import dev.orozar.OrozarBootstrap;
import net.neoforged.fml.common.Mod;

/** NeoForge entrypoint. */
@Mod(OrozarBootstrap.MOD_ID)
public final class OrozarNeoForgeInit {

    public OrozarNeoForgeInit() {
        OrozarBootstrap.init();
    }
}
