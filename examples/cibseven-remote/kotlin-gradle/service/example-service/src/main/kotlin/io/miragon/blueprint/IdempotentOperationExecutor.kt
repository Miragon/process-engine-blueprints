package io.miragon.blueprint

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.operation.OperationId
import mu.KotlinLogging
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Runs the work of an external task once per operation: it skips an operation that is already recorded, and otherwise runs
 * the work and records the operation. Check, work and record share one transaction, which the use case joins, so
 * the record commits exactly when the work does. An external task whose completion was lost is delivered again once its
 * lock expires and is completed without repeating its work.
 *
 * An external-task worker wraps its use case call in [runOnce]. The use cases stay unchanged, as other examples share them.
 * The executor lives in the root package, outside the hexagonal layers: an inbound adapter may use exactly one
 * inbound port and no application service, and the executor needs an outbound port.
 */
@Component
class IdempotentOperationExecutor(
    private val processedOperations: ProcessedOperationRepository,
) {

    private val log = KotlinLogging.logger {}

    @Transactional
    fun runOnce(operationId: OperationId, work: () -> Unit) {
        if (processedOperations.exists(operationId)) {
            log.info { "Skipping operation ${operationId.value}, it was already processed" }
            return
        }
        work()
        processedOperations.save(operationId)
    }
}
