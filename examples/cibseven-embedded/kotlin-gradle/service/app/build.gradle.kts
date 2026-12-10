import io.miragon.bpmn.adapter.GenerateBpmnModelsTask
import io.miragon.bpmn.domain.shared.OutputLanguage
import io.miragon.bpmn.domain.shared.ProcessEngine
import org.cibseven.community.process_test_coverage.report.aggregator.ReportAggregatorPluginExtension
import org.springframework.boot.gradle.tasks.bundling.BootBuildImage
import org.springframework.boot.gradle.tasks.bundling.BootJar
import java.math.BigDecimal

buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath(libs.cib7.process.test.coverage.aggregator)
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.kapt)
    alias(libs.plugins.kotlin.jpa)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.springframework)
    alias(libs.plugins.spring.dependency)
    alias(libs.plugins.bpmnToCode)
    alias(libs.plugins.pitest)
}

apply(plugin = "org.cibseven.community.process_test_coverage.report-aggregator")

configure<ReportAggregatorPluginExtension> {
    reportDirectory = "build/reports/process-test-coverage"
}

springBoot {
    buildInfo()
}

dependencies {
    implementation(libs.bundles.defaultService)
    implementation(libs.bundles.database)
    implementation(libs.bundles.cibseven)
    implementation(libs.springdoc)
    implementation(libs.bpmn.to.code.runtime)
    testImplementation(libs.bundles.test)
    testImplementation(libs.bundles.cib7ProcessTest)
    testImplementation(libs.bundles.cib7JGiven)
    testImplementation(libs.bpmn.to.code.testing)
    testImplementation(project(":service:common-architecture-tests"))
}

tasks.register<GenerateBpmnModelsTask>("generateBpmnModels") {
    baseDir = projectDir.toString()
    filePattern = "src/main/resources/bpmn/*.bpmn"
    outputFolderPath = "$projectDir/src/main/kotlin"
    packagePath = "io.miragon.blueprint.adapter.process"
    outputLanguage = OutputLanguage.KOTLIN
    processEngine = ProcessEngine.CAMUNDA_7
}

tasks.named("classes") {
    dependsOn("generateBpmnModels")
}

tasks.test {
    useJUnitPlatform()
    forkEvery = 1
    systemProperty("cibseven-process-test-coverage.target-dir-root", "${layout.buildDirectory.get()}/reports/process-test-coverage/")
    systemProperty("org.cibseven.community.process_test_coverage.ASSERT_AT_LEAST", providers.gradleProperty("processTestCoverageMinimum").getOrElse("1.0"))
    finalizedBy("aggregateProcessTestCoverage")
}

pitest {
    junit5PluginVersion.set("1.2.2")
    // The whole domain, as the nightly run mutates it. The pre-merge job narrows it to the domain classes a
    // pull request changes: -Ppitest.targetClasses=<glob>,<glob> -Ppitest.failWhenNoMutations=false
    targetClasses.set(
        providers
            .gradleProperty("pitest.targetClasses")
            .map { it.split(",") }
            .orElse(listOf("io.miragon.blueprint.domain.*")),
    )
    targetTests.set(listOf("io.miragon.blueprint.*"))
    excludedTestClasses.set(
        listOf(
            "io.miragon.blueprint.adapter.process.*",
            "io.miragon.blueprint.ArchitectureTest*",
        ),
    )
    threads.set(Runtime.getRuntime().availableProcessors())
    timeoutFactor.set(BigDecimal("2.0"))
    avoidCallsTo.set(listOf("kotlin.jvm.internal", "mu", "org.slf4j", "io.github.oshai"))
    mutators.set(listOf("DEFAULTS"))
    outputFormats.set(listOf("HTML", "XML"))
    timestampedReports.set(false)
    mutationThreshold.set(80)
    failWhenNoMutations.set(providers.gradleProperty("pitest.failWhenNoMutations").map(String::toBoolean).orElse(true))
}

tasks.withType<BootJar> {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// OCI image for the backend, built by Spring's Cloud Native Buildpacks integration — no Dockerfile to
// maintain (layered, non-root by default). See docs/adr/0011 and the "Run it in containers" section of
// CONTRIBUTING.md. Build with `./gradlew :service:app:bootBuildImage`.
tasks.named<BootBuildImage>("bootBuildImage") {
    imageName.set("miravelo/cibseven-embedded-example:${project.version}")
    // Pin the JVM the buildpack installs to the version the code targets.
    environment.set(mapOf("BP_JVM_VERSION" to "21"))
}

java.sourceCompatibility = JavaVersion.VERSION_21
