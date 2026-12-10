package io.miragon.blueprint.application.port.outbound

import io.miragon.blueprint.domain.operation.OperationId

/** The operations a job worker has already carried out, so a redelivered job does not repeat its work. */
interface ProcessedOperationRepository {
    fun exists(operationId: OperationId): Boolean
    fun save(operationId: OperationId)
}
