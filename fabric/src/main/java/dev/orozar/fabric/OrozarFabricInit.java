package dev.orozar.fabric;

import dev.orozar.OrozarBootstrap;

/** Fabric entrypoint (no Fabric API dependency). */
public final class OrozarFabricInit {

    public OrozarFabricInit() {
        OrozarBootstrap.init();
    }
}
