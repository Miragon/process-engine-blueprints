package io.miragon.common.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaAnnotation
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.core.importer.ImportOption.OnlyIncludeTests
import com.tngtech.archunit.lang.CompositeArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * ArchUnit half of the combined suite: general coding guidelines that rely on the resolved bytecode
 * graph (package structure, freedom of cycles, no `println`, no disabled tests).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BasicCodingGuidelinesTest(
    val pathFromRoot: String,
) {

    private var allClasses =
        ClassFileImporter()
            .importPackages(pathFromRoot)

    private val productionClasses =
        ClassFileImporter()
            .withImportOption(DoNotIncludeTests())
            .importPackages(pathFromRoot)

    private val testClasses =
        ClassFileImporter()
            .withImportOption(OnlyIncludeTests())
            .importPackages(pathFromRoot)

    private val junitAnnotationThatSkipsTheTest =
        DescribedPredicate.describe<JavaAnnotation<*>>("a JUnit annotation that skips the test") { annotation ->
            val annotationName = annotation.rawType.name
            annotationName == "org.junit.jupiter.api.Disabled" ||
                annotationName.startsWith("org.junit.jupiter.api.condition.Disabled") ||
                annotationName == "org.junit.Ignore"
        }

    @Test
    fun `each class has package declaration`() {
        ArchRuleDefinition
            .classes()
            .should()
            .resideInAnyPackage("$pathFromRoot..")
            .because("every class lives below the root package: move it there")
            .check(allClasses)
    }

    @Test
    fun `the root package holds only the Spring Boot application`() {
        ArchRuleDefinition
            .classes()
            .that()
            .resideInAPackage(pathFromRoot)
            .and()
            .areTopLevelClasses()
            .and()
            .haveSimpleNameNotEndingWith("Kt") // the file facade that holds `fun main`
            .should()
            .beAnnotatedWith(SPRING_BOOT_APPLICATION)
            .because(
                "the root package holds only the @SpringBootApplication class: " +
                    "move every other class into the domain, the application layer or the adapter it belongs to",
            ).check(productionClasses)
    }

    @Test
    fun `classes are free of cycles`() {
        SlicesRuleDefinition
            .slices()
            .matching("$pathFromRoot.(**)")
            .should()
            .beFreeOfCycles()
            .because("packages must not depend on each other in a cycle: move the shared type into one of them, or depend on a port instead")
            .check(productionClasses)
    }

    @Test
    fun `production code does not use println or System out`() {
        ArchRuleDefinition
            .noClasses()
            .should()
            .callMethod(java.io.PrintStream::class.java, "println", Any::class.java)
            .because("diagnostics go through a logger: log through SLF4J instead of println or System.out")
            .check(productionClasses)
    }

    @Test
    fun `tests are not disabled`() {
        CompositeArchRule
            .of(ArchRuleDefinition.noClasses().should().beAnnotatedWith(junitAnnotationThatSkipsTheTest))
            .and(ArchRuleDefinition.noMethods().should().beAnnotatedWith(junitAnnotationThatSkipsTheTest))
            .because("tests are not disabled: fix the behaviour or delete the test; a skipped test hides a broken behaviour")
            .check(testClasses)
    }

    private companion object {

        /** Named, not referenced: this suite does not depend on Spring Boot. */
        const val SPRING_BOOT_APPLICATION = "org.springframework.boot.autoconfigure.SpringBootApplication"
    }
}
