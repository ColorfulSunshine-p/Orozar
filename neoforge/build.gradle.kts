plugins {
    id("net.neoforged.moddev")
}

version = rootProject.version

base {
    archivesName.set("orozar-neoforge")
}

repositories {
    mavenCentral()
}

val neoforgeVersion = providers.gradleProperty("neoforge_version").get()
val lwjglVersion = providers.gradleProperty("lwjgl_version").get()
val nightConfigVersion = providers.gradleProperty("night_config_version").get()

// Shared, loader-agnostic core (~98% of the codebase).
sourceSets.main.get().java.srcDir(rootProject.file("common/src/main/java"))
sourceSets.main.get().java.srcDir(rootProject.file("common/src/mixin/java"))
sourceSets.main.get().resources.srcDir(rootProject.file("common/src/main/resources"))

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(providers.gradleProperty("java_version").get().toInt())
    }
    withSourcesJar()
}

neoForge {
    enable {
        version = neoforgeVersion
        // 26.1+ is unobfuscated; skip decompile/recompile for a fast, reproducible build.
        setDisableRecompilation(true)
    }

    mods {
        create("orozar") {
            sourceSet(sourceSets.main.get())
        }
    }

    runs {
        create("client") { client() }
        create("server") { server() }
    }
}

val lwjglNatives = listOf(
    "natives-windows",
    "natives-windows-arm64",
    "natives-linux",
    "natives-linux-arm64",
    "natives-macos",
    "natives-macos-arm64"
)

dependencies {
    // NeoForge ships night-config natively: compile-only, never re-bundled.
    add("compileOnly", "com.electronwill.night-config:core:$nightConfigVersion")
    add("compileOnly", "com.electronwill.night-config:toml:$nightConfigVersion")

    add("implementation", "org.lwjgl:lwjgl-vulkan:$lwjglVersion")
    add("jarJar", "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos")
    add("jarJar", "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos-arm64")

    for (module in listOf("lwjgl-shaderc", "lwjgl-vma")) {
        add("implementation", "org.lwjgl:$module:$lwjglVersion")
        add("jarJar", "org.lwjgl:$module:$lwjglVersion")
        for (classifier in lwjglNatives) {
            add("jarJar", "org.lwjgl:$module:$lwjglVersion:$classifier")
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(providers.gradleProperty("java_version").get().toInt())
}

tasks.processResources {
    inputs.property("version", project.version.toString())
    filesMatching("META-INF/neoforge.mods.toml") {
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
