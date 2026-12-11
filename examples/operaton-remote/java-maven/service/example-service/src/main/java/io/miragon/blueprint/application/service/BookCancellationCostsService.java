package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class BookCancellationCostsService implements BookCancellationCostsUseCase {

    private final BikeDealerPort bikeDealer;
    private final ProcessedOperationRepository processedOperations;

    public BookCancellationCostsService(BikeDealerPort bikeDealer, ProcessedOperationRepository processedOperations) {
        this.bikeDealer = bikeDealer;
        this.processedOperations = processedOperations;
    }

    @Override
    public void bookCosts(OrderId orderId, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        bikeDealer.bookCancellationCosts(orderId);
        processedOperations.save(operationId);
    }
}
