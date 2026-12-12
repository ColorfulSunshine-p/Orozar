plugins {
    id("net.fabricmc.fabric-loom")
}

version = rootProject.version

base {
    archivesName.set("orozar-fabric")
}

repositories {
    mavenCentral()
}

val minecraftVersion = providers.gradleProperty("minecraft_version").get()
val loaderVersion = providers.gradleProperty("fabric_loader_version").get()
val lwjglVersion = providers.gradleProperty("lwjgl_version").get()
val nightConfigVersion = providers.gradleProperty("night_config_version").get()

// Shared, loader-agnostic core (~98% of the codebase).
sourceSets.main.get().java.srcDir(rootProject.file("common/src/main/java"))
// Mixins reference vanilla classes, so they live in their own source root and
// are compiled with the loader's Minecraft classpath (not in standalone :common).
sourceSets.main.get().java.srcDir(rootProject.file("common/src/mixin/java"))
sourceSets.main.get().resources.srcDir(rootProject.file("common/src/main/resources"))

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(providers.gradleProperty("java_version").get().toInt())
    }
    withSourcesJar()
}

loom {
    mods {
        create("orozar") {
            sourceSet(sourceSets.main.get())
        }
    }
}

// Win/Linux/Mac x64 + ARM64 native classifiers for the bundled Vulkan modules.
val lwjglNatives = listOf(
    "natives-windows",
    "natives-windows-arm64",
    "natives-linux",
    "natives-linux-arm64",
    "natives-macos",
    "natives-macos-arm64"
)

dependencies {
    // 26.1+ Loom: unobfuscated, no `mappings` declaration, no remap of project deps.
    add("minecraft", "com.mojang:minecraft:$minecraftVersion")
    add("implementation", "net.fabricmc:fabric-loader:$loaderVersion")

    // Comment-preserving config parser, bundled as a plain library (NOT a mod).
    add("implementation", "com.electronwill.night-config:core:$nightConfigVersion")
    add("implementation", "com.electronwill.night-config:toml:$nightConfigVersion")
    add("include", "com.electronwill.night-config:core:$nightConfigVersion")
    add("include", "com.electronwill.night-config:toml:$nightConfigVersion")

    // Vulkan bindings: vanilla provides these on 26.2+; only MoltenVK natives
    // are bundled here so macOS stays self-contained.
    add("implementation", "org.lwjgl:lwjgl-vulkan:$lwjglVersion")
    add("include", "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos")
    add("include", "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos-arm64")

    // shaderc (GLSL 460 -> SPIR-V 1.5) and VMA are not shipped by vanilla.
    for (module in listOf("lwjgl-shaderc", "lwjgl-vma")) {
        add("implementation", "org.lwjgl:$module:$lwjglVersion")
        add("include", "org.lwjgl:$module:$lwjglVersion")
        for (classifier in lwjglNatives) {
            add("include", "org.lwjgl:$module:$lwjglVersion:$classifier")
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(providers.gradleProperty("java_version").get().toInt())
}

tasks.processResources {
    inputs.property("version", project.version.toString())
    filesMatching("fabric.mod.json") {
        expand(mapOf("version" to project.version.toString()))
    }
}

tasks.jar {
    from(rootProject.file("LICENSE")) {
        rename { "LICENSE_orozar" }
    }
    from(rootProject.file("COPYING")) {
        rename { "COPYING_orozar" }
    }
}
