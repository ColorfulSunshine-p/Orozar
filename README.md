# Orozar

**Vulkan 1.2+ compute and three-tier Java 25 bytecode engine for Minecraft terrain, biome and LOD world generation.**

Orozar lowers vanilla `DensityFunction` graphs into an SSA middle-end (OIR) and executes them on an isolated logical `VkDevice` bound to the physical GPU's 16-byte `deviceUUID`, with a flag-free Java 25 `java.lang.classfile` CPU fallback. Minecraft 26.1+ ships unobfuscated bytecode, so the same sources compile on Fabric and NeoForge with no refmaps.

- Target: Minecraft 26.1+ (built against 26.3), Java 25, Gradle 9.4 (wrapper 9.4.1)
- Loaders: Fabric Loader 0.19+, NeoForge 26.1+
- **Required external mods: none** — not even Fabric API. Sodium/YACL/ModMenu/DH/Voxy/spark are optional soft hooks under `dev.orozar.compat.*`.

## Repository layout

```
settings.gradle.kts          # include("common", "fabric", "neoforge")
build.gradle.kts             # shared plugin versions + orozarBuild aggregate task
gradle.properties            # minecraft=26.3, loom=1.16.3, mdg=2.0.142, lwjgl=3.4.1
common/                      # ~98% loader-agnostic source holder + config/orozar.toml
fabric/                      # OrozarFabricInit, fabric.mod.json, JiJ natives
neoforge/                    # @Mod("orozar"), neoforge.mods.toml, JarJar natives
```

`:common` is compiled into both loader projects via `sourceSets` (no remap, no refmap). The default config lives at `common/src/main/resources/config/orozar.toml` and is written to `config/orozar.toml` on first launch.

## Build

```bat
gradlew orozarBuild
```

Outputs: `fabric/build/libs/orozar-fabric-<version>.jar` and
`neoforge/build/libs/orozar-neoforge-<version>.jar`.

> Toolchain note: the plan's `loom=1.18.2` cannot be used here — that release
> declares a Gradle 9.7 plugin API and is rejected by Gradle 9.4. Loom 1.16.3
> is the newest release built against Gradle 9.4 and still provides the
> non-obfuscated `net.fabricmc.fabric-loom` plugin for Minecraft 26.1+.

## Implementation status

1. **Multi-loader Gradle 9.4 setup, loader metadata, config schema** — done.
2. **DensityFunction AST extractor + SSA OIR** — done: reflective extractor (no MC compile dep), hash-consed OIR builder, spline flattening, 2D column hoisting, DCE, reference interpreter and flag-free Java 25 `java.lang.classfile` HiddenClass kernel.
3. **Isolated Vulkan 1.2+ compute engine** — done: physical-device enumeration with 16-byte deviceUUID affinity via FFM downcall, private logical device/compute queue/command pool, (5,5,16) workgroups, odd-padded SRAM stride, VMA SSBOs + FFM staging, GLSL→SPIR-V via glslang, UUID/CRC pipeline-cache guard, device-lost supervision/recovery.
4. **Async scheduler + parity + diagnostics** — done: VarHandle MPSC ring, coalescing batch scheduler with EMA governor, interval-arithmetic STRICT_PARITY guard, F3/SystemReport telemetry, unobfuscated Mixins for RandomState/Commands/DebugScreenOverlay.

## Verification

```bat
gradlew :common:oirSelfTest :common:vulkanSelfTest :common:runtimeSelfTest
gradlew orozarBuild
```

`oirSelfTest` compares the OIR interpreter against the generated HiddenClass kernel and checks CSE/splines/hoisting; `vulkanSelfTest` checks workgroup geometry, adapter classification and pipeline-cache validation without a GPU; `runtimeSelfTest` stress-tests the MPSC ring and interval arithmetic. CI/ASCII-path hosts additionally run the JUnit suite via `:common:test`.

## License

LGPL-3.0-or-later. See `LICENSE` (LGPL-3.0) and `COPYING` (GPL-3.0, incorporated by reference).
