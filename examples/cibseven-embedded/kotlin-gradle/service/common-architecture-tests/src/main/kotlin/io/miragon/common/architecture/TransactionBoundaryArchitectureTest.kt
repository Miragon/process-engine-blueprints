package io.miragon.common.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaAnnotation
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * Keeps transactions in the application services: a service implements a use case and orchestrates its ports, so
 * it alone decides what commits together. A transaction opened in an adapter splits a use case into parts that
 * commit apart. Every exception rolls the transaction back: an expected outcome of a use case is a return value, so
 * no transaction exempts an exception from its rollback.
 *
 * [ServiceArchitectureTest] runs it with the application services as the only transactional package. A service whose
 * integration needs a transaction elsewhere names that package as well, and says why.
 *
 * [productionCode] decides which classes count as production code. The guardrail proofs widen it to their
 * fixtures, which compile with the tests.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class TransactionBoundaryArchitectureTest(
    rootPackage: String,
    private val transactionalPackages: List<String>,
    productionCode: ImportOption = DoNotIncludeTests(),
) {

    private val productionClasses =
        ClassFileImporter()
            .withImportOption(productionCode)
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

    @Test
    fun `transactional classes roll back on every exception`() {
        noClasses()
            .should()
            .beAnnotatedWith(EXEMPTING_EXCEPTIONS_FROM_ROLLBACK)
            .because(BECAUSE_EXCEPTIONS_ROLL_BACK)
            .check(productionClasses)
    }

    @Test
    fun `transactional methods roll back on every exception`() {
        noMethods()
            .should()
            .beAnnotatedWith(EXEMPTING_EXCEPTIONS_FROM_ROLLBACK)
            .because(BECAUSE_EXCEPTIONS_ROLL_BACK)
            .check(productionClasses)
    }

    private companion object {
        const val SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional"
        const val JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional"
        const val BECAUSE =
            "the service that implements a use case owns its transaction: move @Transactional to the service " +
                "and let the adapter join it"
        const val BECAUSE_EXCEPTIONS_ROLL_BACK =
            "expected outcomes are return values and exceptions roll back: return the outcome from the use case " +
                "instead of throwing it past the transaction"

        /** The attributes of each `@Transactional` that exempt exceptions from the rollback. */
        val ROLLBACK_EXEMPTIONS =
            mapOf(
                SPRING_TRANSACTIONAL to listOf("noRollbackFor", "noRollbackForClassName"),
                JAKARTA_TRANSACTIONAL to listOf("dontRollbackOn"),
            )

        val EXEMPTING_EXCEPTIONS_FROM_ROLLBACK: DescribedPredicate<JavaAnnotation<*>> =
            DescribedPredicate.describe("@Transactional exempting exceptions from rollback") { annotation ->
                ROLLBACK_EXEMPTIONS[annotation.rawType.name].orEmpty().any { attribute ->
                    (annotation.get(attribute).orElse(null) as? Array<*>)?.isNotEmpty() == true
                }
            }
    }
}
