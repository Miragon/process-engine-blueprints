plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.springframework)
    alias(libs.plugins.spring.dependency)
}

group = "io.miragon.blueprint"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    // the configuration classes need Spring types; the adapter (and with it the Camunda client) is a runtime concern only
    implementation(libs.spring.context)
    runtimeOnly(libs.vanillabpCamunda8Adapter)
}

tasks.bootJar {
    enabled = false
}

tasks.jar {
    enabled = true
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

kotlin {
    jvmToolchain(21)
}