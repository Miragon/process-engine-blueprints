package io.miragon.common.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Keeps transactions in the application services: a service implements a use case and orchestrates its ports, so
 * it alone decides what commits together. A transaction opened in an adapter splits a use case into parts that
 * commit apart. Every exception rolls the transaction back: an expected outcome of a use case is a return value, so
 * no transaction exempts an exception from its rollback.
 *
 * <p>{@link ServiceArchitectureTest} runs it with the application services as the only transactional package. A
 * service whose integration needs a transaction elsewhere names that package as well, and says why.
 */
public abstract class TransactionBoundaryArchitectureTest {

    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    private static final String BECAUSE =
            "the service that implements a use case owns its transaction: move @Transactional to the service"
                    + " and let the adapter join it";
    private static final String BECAUSE_EXCEPTIONS_ROLL_BACK =
            "expected outcomes are return values and exceptions roll back: return the outcome from the use case"
                    + " instead of throwing it past the transaction";

    /** The attributes of each {@code @Transactional} that exempt exceptions from the rollback. */
    private static final Map<String, List<String>> ROLLBACK_EXEMPTIONS = Map.of(
            SPRING_TRANSACTIONAL, List.of("noRollbackFor", "noRollbackForClassName"),
            JAKARTA_TRANSACTIONAL, List.of("dontRollbackOn"));

    private static final DescribedPredicate<JavaAnnotation<?>> EXEMPTING_EXCEPTIONS_FROM_ROLLBACK =
            DescribedPredicate.describe(
                    "@Transactional exempting exceptions from rollback",
                    annotation -> ROLLBACK_EXEMPTIONS.getOrDefault(annotation.getRawType().getName(), List.of()).stream()
                            .anyMatch(attribute -> annotation.get(attribute)
                                    .filter(value -> value instanceof Object[] values && values.length > 0)
                                    .isPresent()));

    protected abstract String rootPackage();

    /**
     * Which classes count as production code. The guardrail proofs widen it to their fixtures, which compile with the
     * tests.
     */
    protected ImportOption productionCode() {
        return new ImportOption.DoNotIncludeTests();
    }

    /** The packages whose classes may be transactional, for example {@code ..application.service..}. */
    protected abstract List<String> transactionalPackages();

    @Test
    void onlyApplicationServicesAreTransactional() {
        noClasses()
                .that().resideOutsideOfPackages(transactionalPackages().toArray(String[]::new))
                .should().beAnnotatedWith(SPRING_TRANSACTIONAL)
                .orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .because(BECAUSE)
                .check(productionClasses());
    }

    @Test
    void onlyMethodsOfApplicationServicesAreTransactional() {
        noMethods()
                .that().areDeclaredInClassesThat().resideOutsideOfPackages(transactionalPackages().toArray(String[]::new))
                .should().beAnnotatedWith(SPRING_TRANSACTIONAL)
                .orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .because(BECAUSE)
                .check(productionClasses());
    }

    @Test
    void transactionalClassesRollBackOnEveryException() {
        noClasses()
                .should().beAnnotatedWith(EXEMPTING_EXCEPTIONS_FROM_ROLLBACK)
                .because(BECAUSE_EXCEPTIONS_ROLL_BACK)
                .check(productionClasses());
    }

    @Test
    void transactionalMethodsRollBackOnEveryException() {
        noMethods()
                .should().beAnnotatedWith(EXEMPTING_EXCEPTIONS_FROM_ROLLBACK)
                .because(BECAUSE_EXCEPTIONS_ROLL_BACK)
                .check(productionClasses());
    }

    private JavaClasses productionClasses() {
        return new ClassFileImporter()
                .withImportOption(productionCode())
                .importPackages(rootPackage());
    }
}
