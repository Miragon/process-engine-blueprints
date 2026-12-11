package io.miragon.blueprint.adapter.outbound.db;

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.operation.OperationId;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class ProcessedOperationPersistenceAdapter implements ProcessedOperationRepository {

    private final ProcessedOperationJpaRepository repository;

    public ProcessedOperationPersistenceAdapter(ProcessedOperationJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean exists(OperationId operationId) {
        return repository.existsById(operationId.value());
    }

    @Override
    public void save(OperationId operationId) {
        repository.save(new ProcessedOperationEntity(operationId.value(), Instant.now()));
    }
}
