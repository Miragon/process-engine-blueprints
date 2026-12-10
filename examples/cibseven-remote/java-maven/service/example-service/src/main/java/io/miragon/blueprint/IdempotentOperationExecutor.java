package io.miragon.blueprint;

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.operation.OperationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the work of an external task once per operation: it skips an operation that is already recorded, and otherwise runs
 * the work and records the operation. Check, work and record share one transaction, which the use case joins, so
 * the record commits exactly when the work does. An external task whose completion was lost is delivered again once its
 * lock expires and is completed without repeating its work.
 *
 * <p>An external-task worker wraps its use case call in {@link #runOnce}. The use cases stay unchanged, as other examples share
 * them. The executor lives in the root package, outside the hexagonal layers: an inbound adapter may use exactly one
 * inbound port and no application service, and the executor needs an outbound port.
 */
@Component
public class IdempotentOperationExecutor {

    private static final Logger log = LoggerFactory.getLogger(IdempotentOperationExecutor.class);

    private final ProcessedOperationRepository processedOperations;

    public IdempotentOperationExecutor(ProcessedOperationRepository processedOperations) {
        this.processedOperations = processedOperations;
    }

    @Transactional
    public void runOnce(OperationId operationId, Runnable work) {
        if (processedOperations.exists(operationId)) {
            log.info("Skipping operation {}, it was already processed", operationId.value());
            return;
        }
        work.run();
        processedOperations.save(operationId);
    }
}
