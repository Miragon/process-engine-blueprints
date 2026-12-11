package io.miragon.blueprint.adapter.outbound.db

import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories

/**
 * Adds the JPA idempotency registry of process-engine-worker to the service's own entities and repositories. The
 * registry stores the result of every worker invocation in `task_log_entry_`, so a task that is delivered again after
 * its completion was lost is completed with the stored result instead of running the worker a second time.
 *
 * Its entity and repository live outside the service's package, so the scan names both. It is a configuration of its
 * own rather than annotations on the application class, which the test slices would pick up.
 */
@Configuration
@EntityScan(basePackages = [SERVICE_PACKAGE, IDEMPOTENCY_REGISTRY_PACKAGE])
@EnableJpaRepositories(basePackages = [SERVICE_PACKAGE, IDEMPOTENCY_REGISTRY_PACKAGE])
class IdempotencyRegistryConfiguration

private const val SERVICE_PACKAGE = "io.miragon.blueprint"
private const val IDEMPOTENCY_REGISTRY_PACKAGE = "dev.bpmcrafters.processengine.worker.idempotency"
