package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SendSignatureReminderServiceTest {

    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final NotificationPort notification = mock(NotificationPort.class);
    private final ProcessedOperationRepository processedOperations = mock(ProcessedOperationRepository.class);
    private final OperationId operationId = new OperationId("operation-1");
    private final SendSignatureReminderService underTest =
            new SendSignatureReminderService(repository, notification, processedOperations);

    @Test
    void sendSignatureReminderLoadsTheApplicationAndRemindsTheCustomer() {

        // given: an application in the repository
        LeasingApplication application = testLeasingApplication().build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));

        // when: the signature reminder is sent
        underTest.sendSignatureReminder(application.id(), operationId);

        // then: the application is loaded and the customer is reminded
        verify(repository).findById(application.id());
        verify(notification).send(any(), eq(application));
        verify(processedOperations).save(operationId);
        verifyNoMoreInteractions(repository, notification);
    }

    @Test
    void sendSignatureReminderFailsForAnUnknownApplication() {

        // given: an application id the repository does not know
        ApplicationId unknownId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"));
        when(repository.findById(unknownId)).thenReturn(Optional.empty());

        // when / then: the lookup fails and nobody is reminded
        assertThatThrownBy(() -> underTest.sendSignatureReminder(unknownId, operationId))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessage("Unknown application " + unknownId);

        verify(repository).findById(unknownId);
        verifyNoInteractions(notification);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void sendSignatureReminderRepeatsNoWorkForAnOperationThatWasCarriedOutBefore() {

        // given: an earlier delivery of the job already carried out the operation
        when(processedOperations.exists(operationId)).thenReturn(true);

        // when: the job is delivered again
        underTest.sendSignatureReminder(new ApplicationId(UUID.randomUUID()), operationId);

        // then: no port is called and the operation is not recorded again
        verify(processedOperations, never()).save(any());
        verifyNoInteractions(repository, notification);
    }
}
