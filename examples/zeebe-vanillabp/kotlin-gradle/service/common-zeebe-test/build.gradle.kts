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
    implementation(libs.bpmnToCodeRuntime)
    // Camunda Process Test (and with it the Camunda client) talks to the cluster CamundaCluster starts; no adapter, no starter
    implementation(libs.camundaProcessTest)
    implementation(libs.testcontainers)
    implementation(libs.spring.test)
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
