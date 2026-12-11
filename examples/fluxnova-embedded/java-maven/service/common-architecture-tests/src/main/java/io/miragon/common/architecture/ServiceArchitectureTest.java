package io.miragon.common.architecture;

import java.util.List;
import org.junit.jupiter.api.Nested;

/**
 * A single, ready-to-use ArchUnit architecture suite for a service. A service wires up the full suite
 * with one class:
 *
 * <pre>{@code
 * class ArchitectureTest extends ServiceArchitectureTest {
 *     protected String rootPackage() { return "io.miragon.blueprint"; }
 * }
 * }</pre>
 *
 * <p>ArchUnit reads compiled <strong>bytecode</strong>, so it sees the fully resolved dependency
 * graph. It owns the dependency &amp; structure rules ({@link HexagonalArchitectureTest}), naming
 * conventions ({@link NamingConventionArchitectureTest}), freedom of cycles, the no-{@code println}
 * check and no disabled tests ({@link BasicCodingGuidelinesTest}), and transactions only in the application
 * services ({@link TransactionBoundaryArchitectureTest}). The two source-structure guidelines Konsist used to own
 * (no wildcard imports, one top-level type per file) are enforced by Checkstyle in the Maven build.
 *
 * <p>This module is <strong>self-contained</strong>: it carries the ArchUnit dependency and its own
 * copies of the rules, so it can be dropped into a service as a single test dependency.
 */
public abstract class ServiceArchitectureTest {

    protected abstract String rootPackage();

    /**
     * The packages whose classes may be transactional. A service whose integration needs a transaction outside its
     * application services adds that package to {@code ..application.service..}.
     */
    protected List<String> transactionalPackages() {
        return List.of("..application.service..");
    }

    @Nested
    class Dependencies extends HexagonalArchitectureTest {
        @Override
        protected String rootPackage() {
            return ServiceArchitectureTest.this.rootPackage();
        }
    }

    @Nested
    class Naming extends NamingConventionArchitectureTest {
        @Override
        protected String rootPackage() {
            return ServiceArchitectureTest.this.rootPackage();
        }
    }

    @Nested
    class CodingGuidelines extends BasicCodingGuidelinesTest {
        @Override
        protected String rootPackage() {
            return ServiceArchitectureTest.this.rootPackage();
        }
    }

    @Nested
    class Transactions extends TransactionBoundaryArchitectureTest {
        @Override
        protected String rootPackage() {
            return ServiceArchitectureTest.this.rootPackage();
        }

        @Override
        protected List<String> transactionalPackages() {
            return ServiceArchitectureTest.this.transactionalPackages();
        }
    }
}
