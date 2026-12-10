package io.miragon.blueprint.adapter.outbound.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity(name = "processed_operations")
public class ProcessedOperationEntity {

    @Id
    @Column(name = "operation_id", nullable = false)
    private String operationId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedOperationEntity() {
    }

    public ProcessedOperationEntity(String operationId, Instant processedAt) {
        this.operationId = operationId;
        this.processedAt = processedAt;
    }

    public String getOperationId() {
        return operationId;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
