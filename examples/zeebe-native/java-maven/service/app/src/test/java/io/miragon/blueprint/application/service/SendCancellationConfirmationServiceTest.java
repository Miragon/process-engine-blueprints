package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.NotificationPort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SendCancellationConfirmationServiceTest {

    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final NotificationPort notification = mock(NotificationPort.class);
    private final ProcessedOperationRepository processedOperations = mock(ProcessedOperationRepository.class);
    private final OperationId operationId = new OperationId("operation-1");
    private final SendCancellationConfirmationService underTest =
        new SendCancellationConfirmationService(repository, notification, processedOperations);

    @Test
    @DisplayName("sendCancellationConfirmation loads the application, notifies the customer and persists the cancelled status")
    void sendCancellationConfirmationLoadsTheApplicationNotifiesTheCustomerAndPersistsTheCancelledStatus() {

        // given: an application in the repository
        LeasingApplication application = testLeasingApplication().build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // when: the cancellation confirmation is sent
        underTest.sendCancellationConfirmation(application.id(), operationId);

        // then: the application is loaded, the customer informed and the application saved as CANCELLED
        verify(repository).findById(application.id());
        verify(notification).send(any(), eq(application));
        verify(repository).save(argThat(it -> it.status() == LeasingStatus.CANCELLED));
        verify(processedOperations).save(operationId);
        verifyNoMoreInteractions(repository, notification);
    }

    @Test
    @DisplayName("sendCancellationConfirmation fails for an unknown application")
    void sendCancellationConfirmationFailsForAnUnknownApplication() {

        // given: no application is stored under the id
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        when(repository.findById(id)).thenReturn(Optional.empty());

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404
        assertThatThrownBy(() -> underTest.sendCancellationConfirmation(id, operationId))
            .isInstanceOf(ApplicationNotFoundException.class)
            .hasMessage("Unknown application " + id);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("sendCancellationConfirmation repeats no work for an operation that was carried out before")
    void sendCancellationConfirmationRepeatsNoWorkForAnOperationThatWasCarriedOutBefore() {

        // given: an earlier delivery of the job already carried out the operation
        when(processedOperations.exists(operationId)).thenReturn(true);

        // when: the job is delivered again
        underTest.sendCancellationConfirmation(new ApplicationId(UUID.randomUUID()), operationId);

        // then: no port is called and the operation is not recorded again
        verify(processedOperations, never()).save(any());
        verifyNoInteractions(repository, notification);
    }
}
