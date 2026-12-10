package io.miragon.blueprint.adapter.outbound.db

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class ProcessedOperationPersistenceAdapter(
    private val repository: ProcessedOperationJpaRepository,
) : ProcessedOperationRepository {

    override fun exists(operationId: OperationId): Boolean = repository.existsById(operationId.value)

    override fun save(operationId: OperationId) {
        repository.save(ProcessedOperationEntity(operationId.value, Instant.now()))
    }
}
