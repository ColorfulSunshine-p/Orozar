pluginManagement {
    repositories {
        maven { name = "Fabric"; url = uri("https://maven.fabricmc.net/") }
        maven { name = "NeoForge"; url = uri("https://maven.neoforged.net/releases/") }
        mavenCentral()
        gradlePluginPortal()
    }
    // Plugin versions are declared once here and reused by :fabric / :neoforge.
    // Keep in sync with loom_version / mdg_version in gradle.properties.
    plugins {
        // 1.18.x requires Gradle 9.7; 1.16.x is the newest line built for Gradle 9.4.
        id("net.fabricmc.fabric-loom") version "1.16.3"
        id("net.neoforged.moddev") version "2.0.142"
    }
}

rootProject.name = "orozar"

// ~98% of the codebase is loader-agnostic and lives in :common. The common
// sources/resources are compiled into both :fabric and :neoforge directly,
// which is safe because Minecraft 26.1+ ships unobfuscated official names.
include("common", "fabric", "neoforge")
