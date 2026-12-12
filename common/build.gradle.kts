// :common holds the loader-agnostic core. It is compiled standalone here
// (for unit tests) and its sources/resources are also compiled directly into
// :fabric and :neoforge. Minecraft 26.1+ is unobfuscated, so one set of
// official-name sources works on both loaders with no refmaps or remapping.
plugins {
    `java-library`
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(providers.gradleProperty("java_version").get().toInt())
    }
    withSourcesJar()
}

val nightConfigVersion = providers.gradleProperty("night_config_version").get()
val lwjglVersion = providers.gradleProperty("lwjgl_version").get()

dependencies {
    api("com.electronwill.night-config:core:$nightConfigVersion")
    api("com.electronwill.night-config:toml:$nightConfigVersion")

    // The Vulkan engine compiles here but the bindings/natives are bundled by
    // the loader projects (JiJ / JarJar) — never required at runtime for the
    // CPU fallback.
    compileOnly("org.lwjgl:lwjgl:$lwjglVersion")
    compileOnly("org.lwjgl:lwjgl-vulkan:$lwjglVersion")
    compileOnly("org.lwjgl:lwjgl-vma:$lwjglVersion")
    compileOnly("org.lwjgl:lwjgl-shaderc:$lwjglVersion")
    // Mixin annotations are supplied by both loaders at runtime; compile-only here.
    compileOnly("net.fabricmc:sponge-mixin:0.17.5+mixin.0.8.7")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(providers.gradleProperty("java_version").get().toInt())
}

tasks.test {
    useJUnitPlatform()
    // Gradle 9.4's forked test worker writes its @argfile without escaping
    // non-ASCII path separators (e.g. "Nuñez"), so GradleWorkerMain cannot be
    // found on such Windows hosts. CI/ASCII paths still run the JUnit suite;
    // non-ASCII hosts run the identical checks via :common:oirSelfTest.
    val asciiWorkspace = System.getProperty("user.dir").all { it.code < 128 }
    enabled = asciiWorkspace
}

tasks.register<JavaExec>("oirSelfTest") {
    group = "orozar"
    description = "Runs the OIR/CPU-kernel checks in-process (no forked test worker)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.orozar.compiler.OirSelfTest")
}

tasks.register<JavaExec>("vulkanSelfTest") {
    group = "orozar"
    description = "Runs pure Vulkan geometry/adapter/cache checks (no GPU required)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.orozar.runtime.vulkan.VulkanSelfTest")
}

tasks.register<JavaExec>("runtimeSelfTest") {
    group = "orozar"
    description = "Runs the MPSC scheduler and interval-arithmetic checks."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.orozar.runtime.RuntimeSelfTest")
}
