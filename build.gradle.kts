plugins {
    // Declare plugin versions centrally (settings.gradle.kts) and apply per loader.
    id("net.fabricmc.fabric-loom") apply false
    id("net.neoforged.moddev") apply false
}

allprojects {
    repositories {
        mavenCentral()
        maven { name = "Fabric"; url = uri("https://maven.fabricmc.net/") }
        maven { name = "NeoForge"; url = uri("https://maven.neoforged.net/releases/") }
    }
}

// Convenience aggregate task: builds both loader jars in one invocation.
tasks.register("orozarBuild") {
    group = "orozar"
    description = "Builds the Fabric and NeoForge production jars."
    dependsOn(":fabric:build", ":neoforge:build")
}
