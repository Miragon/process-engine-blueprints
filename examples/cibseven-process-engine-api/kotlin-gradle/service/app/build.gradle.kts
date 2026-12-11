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
    // The process-engine-adapter BOM aligns the process-engine-api / adapter / worker versions.
    implementation(platform(libs.process.engine.adapter.cib7.bom))
    implementation(libs.bundles.defaultService)
    implementation(libs.bundles.database)
    // The embedded CIB seven engine still ships the webapp (Cockpit/Tasklist) and the `/engine-rest`
    // API used by the Bruno e2e scenarios; the process-engine-api layer is added on top of it.
    implementation(libs.bundles.cibseven)
    // process-engine-api: the abstraction used to drive the engine (start/correlate/complete) and to
    // implement the BPMN service tasks as `@ProcessEngineWorker` beans consuming external tasks.
    implementation(libs.bundles.processEngineApi)
    // process-engine-worker 0.8 converts variables with a Jackson 2 ObjectMapper bean. CIB seven 2.2 brought
    // its auto-configuration along, 3.0 no longer does. Drop this with process-engine-worker 0.9 (Jackson 3).
    implementation(libs.spring.jackson2)
    implementation(libs.springdoc)
    implementation(libs.bpmn.to.code.runtime)
    testImplementation(libs.bundles.test)
    testImplementation(libs.bundles.cib7ProcessTest)
    testImplementation(libs.bundles.processEngineApiTesting)
    testImplementation(libs.bpmn.to.code.testing)
    testImplementation(project(":service:common-architecture-tests"))
}

// Generates the typed process API (one node-centric `*ProcessApi` per model plus the shared
// ServiceTasks/Messages/ProcessVariables/Errors/Escalations files) from the BPMN models, so workers
// and tests reference process elements as compile-checked constants.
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
    imageName.set("cibseven-process-engine-api-example/app:${project.version}")
    // Pin the JVM the buildpack installs to the version the code targets.
    environment.set(mapOf("BP_JVM_VERSION" to "21"))
}

java.sourceCompatibility = JavaVersion.VERSION_21
