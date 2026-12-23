rootProject.name = "kotlin-sword"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        // Keep in step with and-bible's gradle/libs.versions.toml (kotlin = "2.4.21"); inside and-bible
        // this file is not evaluated and the root build supplies the plugin.
        id("org.jetbrains.kotlin.multiplatform") version "2.4.21"
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // androidx.sqlite (sqlite-bundled) is only on Google's Maven; and-bible's root build already has google().
        google()
    }
}

// kdom (fi.sykero:kdom) is not published. Inside and-bible the root build includes it; a standalone build takes it from
// a checkout beside this one (git clone https://github.com/Sykero-Software/kdom.git ../kdom).
if (file("../kdom/settings.gradle.kts").isFile) includeBuild("../kdom")
