package io.miragon.blueprint.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.junit.jupiter.api.Test;

class BookCancellationCostsServiceTest {

    private final BikeDealerPort bikeDealer = mock(BikeDealerPort.class);
    private final ProcessedOperationRepository processedOperations = mock(ProcessedOperationRepository.class);
    private final OperationId operationId = new OperationId("operation-1");
    private final BookCancellationCostsService underTest = new BookCancellationCostsService(bikeDealer, processedOperations);

    @Test
    void bookCostsDelegatesTheCostBookingToTheDealer() {
        // given: a placed order
        OrderId orderId = new OrderId("ORDER-900");
        // when: the costs are booked
        underTest.bookCosts(orderId, operationId);
        // then: the dealer out-port books the cancellation costs
        verify(bikeDealer).bookCancellationCosts(orderId);
        verify(processedOperations).save(operationId);
        verifyNoMoreInteractions(bikeDealer);
    }

    @Test
    void bookCostsRepeatsNoWorkForAnOperationThatWasCarriedOutBefore() {

        // given: an earlier delivery of the job already carried out the operation
        when(processedOperations.exists(operationId)).thenReturn(true);

        // when: the job is delivered again
        underTest.bookCosts(new OrderId("ORDER-1"), operationId);

        // then: no port is called and the operation is not recorded again
        verify(processedOperations, never()).save(any());
        verifyNoInteractions(bikeDealer);
    }
}
