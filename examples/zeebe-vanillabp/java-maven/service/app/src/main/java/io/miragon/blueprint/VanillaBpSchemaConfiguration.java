package io.miragon.blueprint;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Creates the four tables VanillaBP 2 owns: the outbox, its payloads, the record of delivered tasks and the claim of the
 * nightly housekeeping. Flyway owns the schema of this service (ADR-0010), so VanillaBP only checks that the tables
 * exist ({@code vanillabp.outbox.create-schema: false}) and this class applies the SQL which ships with
 * {@code io.vanillabp:vanillabp-schema}.
 *
 * <p>That SQL gets a second Flyway run with a history table of its own. Flyway keeps one version timeline per history
 * table, and VanillaBP's {@code V2.0.0} would clash with our {@code V2}; separate timelines also let each side be upgraded
 * without touching the other. The run hangs on Spring Boot's own extension point, a {@link FlywayMigrationStrategy}: Boot
 * calls it from the bean which migrates {@code db/migration}, and the entity manager factory waits for that bean. So our
 * migrations run first, VanillaBP's second, and both are done before the application uses the database. (A
 * {@code Flyway} bean of our own would switch off Boot's Flyway instead, and a {@code FlywayMigrationInitializer} bean
 * would stop Boot's migrations from running.)
 *
 * <p>VanillaBP checks the tables while it builds the outbox bean, and that bean waits for nothing. The second bean below
 * makes it wait for Boot's Flyway, so the order does not depend on which bean Spring happens to build first: a fresh
 * database would otherwise get VanillaBP's tables before ours, and Boot's Flyway would refuse a schema it has no history
 * for.
 *
 * <p>It lives in the root package, next to the application class: bootstrap, outside the hexagonal layers. The tests run
 * on H2 with Flyway off ({@code spring.flyway.enabled=false}), where Boot never calls the strategy and VanillaBP creates
 * the tables itself.
 */
@Configuration(proxyBeanMethods = false)
public class VanillaBpSchemaConfiguration {

    /** The bean of Spring Boot's Flyway, which runs this service's migrations. */
    private static final String BOOT_FLYWAY = "flywayInitializer";

    /** The outbox bean VanillaBP registers for a JPA aggregate (a name, not a type: only the workflow adapters may bind VanillaBP). */
    private static final String VANILLABP_OUTBOX = "vanillaBpJdbcPhaseTwoOutbox";

    @Bean
    public FlywayMigrationStrategy vanillaBpSchemaMigration() {
        return flyway -> {
            flyway.migrate();
            Flyway.configure()
                    .dataSource(flyway.getConfiguration().getDataSource())
                    .locations("classpath:vanillabp/schema/flyway/postgresql")
                    .table("flyway_schema_history_vanillabp")
                    // the schema already holds our own tables next to which this history lives
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .load()
                    .migrate();
        };
    }

    @Bean
    public static BeanFactoryPostProcessor vanillaBpTablesBeforeTheOutbox() {
        return beanFactory -> {
            if (beanFactory.containsBeanDefinition(VANILLABP_OUTBOX) && beanFactory.containsBeanDefinition(BOOT_FLYWAY)) {
                BeanDefinition outbox = beanFactory.getBeanDefinition(VANILLABP_OUTBOX);
                outbox.setDependsOn(StringUtils.addStringToArray(outbox.getDependsOn(), BOOT_FLYWAY));
            }
        };
    }
}
