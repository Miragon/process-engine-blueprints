package io.miragon.blueprint.adapter.inbound.cibseven;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderBikeWorkerTest {

    private final OrderBikeUseCase useCase = mock(OrderBikeUseCase.class);
    private final OrderBikeWorker underTest = new OrderBikeWorker(useCase);

    private final ApplicationId applicationId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
    private final ExternalTask task = mock(ExternalTask.class);
    private final ExternalTaskService service = mock(ExternalTaskService.class);

    @BeforeEach
    void stubBusinessKey() {
        when(task.getBusinessKey()).thenReturn(applicationId.value().toString());
        when(task.getVariable("bikeId")).thenReturn("BIKE-900");
    }

    @Test
    @DisplayName("completes with the order id as output variable")
    void completesWithTheOrderIdAsOutputVariable() {

        // given: the bike was available and an order was placed
        when(useCase.orderBike(applicationId, new BikeId("BIKE-900"))).thenReturn(new Response.Ordered(new OrderId("ORDER-1")));

        // when: the worker runs
        underTest.execute(task, service);

        // then: the process continues with the `orderId` output variable and no BPMN error is raised
        verify(service).complete(task, Map.of("orderId", "ORDER-1"));
        verify(service, never()).handleBpmnError(any(ExternalTask.class), anyString(), anyString());
    }

    @Test
    @DisplayName("raises the bikeUnavailable BPMN error when the dealer cannot deliver the bike")
    void raisesTheBikeUnavailableBpmnErrorWhenTheDealerCannotDeliverTheBike() {

        // given: the dealer has the bike out of stock
        when(useCase.orderBike(applicationId, new BikeId("BIKE-900"))).thenReturn(new Response.Unavailable());

        // when: the worker runs
        underTest.execute(task, service);

        // then: the BPMN error is raised and the task is neither completed nor reported as a failure
        verify(service).handleBpmnError(task, "bikeUnavailable", "Bike BIKE-900 is not available at the dealer");
        verify(service, never()).complete(any(ExternalTask.class), anyMap());
        verify(service, never()).handleFailure(any(ExternalTask.class), anyString(), anyString(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("reports a failure of the use case with the retry budget of the order")
    void reportsAFailureOfTheUseCaseWithTheRetryBudgetOfTheOrder() {

        // given: the dealer is down on the first attempt
        when(task.getRetries()).thenReturn(null);
        when(useCase.orderBike(applicationId, new BikeId("BIKE-900"))).thenThrow(new IllegalStateException("Dealer is down"));

        // when: the worker runs
        underTest.execute(task, service);

        // then: the engine retries the task 3 times, 10 s apart, before it raises an incident
        verify(service).handleFailure(eq(task), eq("Dealer is down"), anyString(), eq(3), eq(10_000L));
        verify(service, never()).complete(any(ExternalTask.class), anyMap());
    }

    @Test
    @DisplayName("does not report a failure when the engine does not take the completion")
    void doesNotReportAFailureWhenTheEngineDoesNotTakeTheCompletion() {

        // given: the order was placed, but the completion does not reach the engine
        when(useCase.orderBike(applicationId, new BikeId("BIKE-900"))).thenReturn(new Response.Ordered(new OrderId("ORDER-1")));
        doThrow(new IllegalStateException("Engine is unreachable")).when(service).complete(eq(task), anyMap());

        // when: the worker runs
        underTest.execute(task, service);

        // then: no retry is spent on work that succeeded; the engine delivers the task again once its lock expires
        verify(service, never()).handleFailure(any(ExternalTask.class), anyString(), anyString(), anyInt(), anyLong());
    }
}
