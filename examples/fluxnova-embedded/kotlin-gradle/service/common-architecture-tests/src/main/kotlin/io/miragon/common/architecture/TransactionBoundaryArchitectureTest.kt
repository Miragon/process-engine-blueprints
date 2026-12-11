package io.miragon.common.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * Keeps transactions in the application services: a service implements a use case and orchestrates its ports, so
 * it alone decides what commits together. A transaction opened in an adapter splits a use case into parts that
 * commit apart.
 *
 * [ServiceArchitectureTest] runs it with the application services as the only transactional package. A service whose
 * integration needs a transaction elsewhere names that package as well, and says why.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class TransactionBoundaryArchitectureTest(
    rootPackage: String,
    private val transactionalPackages: List<String>,
) {

    private val productionClasses =
        ClassFileImporter()
            .withImportOption(DoNotIncludeTests())
            .importPackages(rootPackage)

    @Test
    fun `only application services are transactional`() {
        noClasses()
            .that()
            .resideOutsideOfPackages(*transactionalPackages.toTypedArray())
            .should()
            .beAnnotatedWith(SPRING_TRANSACTIONAL)
            .orShould()
            .beAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .because(BECAUSE)
            .check(productionClasses)
    }

    @Test
    fun `only methods of application services are transactional`() {
        noMethods()
            .that()
            .areDeclaredInClassesThat()
            .resideOutsideOfPackages(*transactionalPackages.toTypedArray())
            .should()
            .beAnnotatedWith(SPRING_TRANSACTIONAL)
            .orShould()
            .beAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .because(BECAUSE)
            .check(productionClasses)
    }

    private companion object {
        const val SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional"
        const val JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional"
        const val BECAUSE =
            "the service that implements a use case owns its transaction: move @Transactional to the service " +
                "and let the adapter join it"
    }
}
