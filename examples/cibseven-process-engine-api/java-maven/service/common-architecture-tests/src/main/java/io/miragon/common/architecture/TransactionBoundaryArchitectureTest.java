package io.miragon.common.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Keeps transactions in the application services: a service implements a use case and orchestrates its ports, so
 * it alone decides what commits together. A transaction opened in an adapter splits a use case into parts that
 * commit apart.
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

    protected abstract String rootPackage();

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

    private JavaClasses productionClasses() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(rootPackage());
    }
}
