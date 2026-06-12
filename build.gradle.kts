plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.25"
    id("org.jetbrains.intellij.platform") version "2.1.0"
}

group = "ru.openide.claudecommit"
version = "1.0.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        // OpenIDE is built on the IntelliJ IDEA Community platform, so we build
        // against IC. OpenIDE 2025.3 runs on JBR 21 / platform build 25x, so we
        // target 2024.2 (same Java 21 baseline) for a clean, compatible build.
        create("IC", "2024.2")
        instrumentationTools()
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "242"
            // No upper bound: stay compatible with current and future OpenIDE builds.
            untilBuild = provider { null }
        }
    }
}

kotlin {
    jvmToolchain(21)
}
