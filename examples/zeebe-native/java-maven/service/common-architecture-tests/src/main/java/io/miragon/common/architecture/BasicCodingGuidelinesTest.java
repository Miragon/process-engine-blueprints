package io.miragon.common.architecture;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.core.importer.Locations;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.io.PrintStream;
import java.net.URI;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/**
 * General coding guidelines that rely on the resolved bytecode graph (package structure, freedom of
 * cycles, no {@code println}, no disabled tests).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class BasicCodingGuidelinesTest {

    private static final DescribedPredicate<JavaAnnotation<?>> JUNIT_ANNOTATION_THAT_SKIPS_THE_TEST =
            DescribedPredicate.describe("a JUnit annotation that skips the test", annotation -> {
                String annotationName = annotation.getRawType().getName();
                return annotationName.equals("org.junit.jupiter.api.Disabled")
                        || annotationName.startsWith("org.junit.jupiter.api.condition.Disabled")
                        || annotationName.equals("org.junit.Ignore");
            });

    /** Named, not referenced: this suite does not depend on Spring Boot. */
    private static final String SPRING_BOOT_APPLICATION = "org.springframework.boot.autoconfigure.SpringBootApplication";

    protected abstract String rootPackage();

    /**
     * Which classes count as production code. The guardrail proofs widen it to their fixtures, which compile with the
     * tests.
     */
    protected ImportOption productionCode() {
        return new ImportOption.DoNotIncludeTests();
    }

    private JavaClasses classesBesideTheRootPackage;
    private JavaClasses productionClasses;
    private JavaClasses testClasses;

    /**
     * Every class of the class folders and jars that hold the root package, whatever its package: a class outside the
     * root package, or in none at all, is imported too.
     */
    private JavaClasses classesBesideTheRootPackage() {
        if (classesBesideTheRootPackage == null) {
            classesBesideTheRootPackage = new ClassFileImporter().importLocations(locationsOfTheRootPackage());
        }
        return classesBesideTheRootPackage;
    }

    private Set<Location> locationsOfTheRootPackage() {
        String rootPackagePath = rootPackage().replace('.', '/') + "/";
        return Locations.ofPackage(rootPackage()).stream()
                .map(location -> location.asURI().toString())
                .map(uri -> uri.endsWith(rootPackagePath) ? uri.substring(0, uri.length() - rootPackagePath.length()) : uri)
                .map(uri -> Location.of(URI.create(uri)))
                .collect(Collectors.toSet());
    }

    private JavaClasses productionClasses() {
        if (productionClasses == null) {
            productionClasses = new ClassFileImporter()
                    .withImportOption(productionCode())
                    .importPackages(rootPackage());
        }
        return productionClasses;
    }

    private JavaClasses testClasses() {
        if (testClasses == null) {
            testClasses = new ClassFileImporter()
                    .withImportOption(new ImportOption.OnlyIncludeTests())
                    .importPackages(rootPackage());
        }
        return testClasses;
    }

    @Test
    void eachClassHasPackageDeclaration() {
        ArchRuleDefinition.classes()
                .should().resideInAnyPackage(rootPackage() + "..")
                .because("every class lives below the root package: move it there")
                .check(classesBesideTheRootPackage());
    }

    @Test
    void theRootPackageHoldsOnlyTheSpringBootApplication() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage(rootPackage())
                .and().areTopLevelClasses()
                .should().beAnnotatedWith(SPRING_BOOT_APPLICATION)
                .because("the root package holds only the @SpringBootApplication class: "
                        + "move every other class into the domain, the application layer or the adapter it belongs to")
                .check(productionClasses());
    }

    @Test
    void classesAreFreeOfCycles() {
        SlicesRuleDefinition.slices()
                .matching(rootPackage() + ".(**)")
                .should().beFreeOfCycles()
                .because("packages must not depend on each other in a cycle: move the shared type into one of them, or depend on a port instead")
                .check(productionClasses());
    }

    @Test
    void productionCodeDoesNotUsePrintlnOrSystemOut() {
        ArchRuleDefinition.noClasses()
                .should().callMethodWhere(target(name("println")).and(target(owner(assignableTo(PrintStream.class)))))
                .because("diagnostics go through a logger: log through SLF4J instead of println or System.out")
                .check(productionClasses());
    }

    @Test
    void testsAreNotDisabled() {
        CompositeArchRule.of(ArchRuleDefinition.noClasses().should().beAnnotatedWith(JUNIT_ANNOTATION_THAT_SKIPS_THE_TEST))
                .and(ArchRuleDefinition.noMethods().should().beAnnotatedWith(JUNIT_ANNOTATION_THAT_SKIPS_THE_TEST))
                .because("tests are not disabled: fix the behaviour or delete the test; a skipped test hides a broken behaviour")
                .check(testClasses());
    }
}
