import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kotlin.kapt) apply false
}

allprojects {
    group = "io.miragon.blueprint"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

subprojects {
    tasks.withType<KotlinCompile> {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
            // Every compiler warning fails the build, in main and test sources alike.
            allWarningsAsErrors.set(true)
        }
    }

    // Complexity and size limits (config/detekt/detekt.yml), part of `check` in every Kotlin module, so a new
    // module cannot go unanalysed. The generated process API is fixed in the generator, not by hand.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        apply(plugin = "dev.detekt")

        extensions.configure<DetektExtension> {
            buildUponDefaultConfig = true
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        }

        tasks.withType<Detekt>().configureEach {
            exclude(
                "**/adapter/process/*ProcessApi.kt",
                "**/adapter/process/ServiceTasks.kt",
                "**/adapter/process/Messages.kt",
                "**/adapter/process/Signals.kt",
                "**/adapter/process/ProcessVariables.kt",
                "**/adapter/process/Errors.kt",
                "**/adapter/process/Escalations.kt",
            )
        }
    }

    // The Spring dependency management pins every org.jetbrains.kotlin artifact to the project's Kotlin version.
    // detekt embeds the Kotlin compiler it was built with and fails on any other, so its classpath keeps the
    // versions it asks for. Registered once that plugin is applied, so this rule runs after its pin.
    pluginManager.withPlugin("io.spring.dependency-management") {
        configurations.matching { it.name.startsWith("detekt") }.configureEach {
            resolutionStrategy.eachDependency {
                if (requested.group == "org.jetbrains.kotlin") {
                    requested.version?.let { useVersion(it) }
                }
            }
        }
    }
}
