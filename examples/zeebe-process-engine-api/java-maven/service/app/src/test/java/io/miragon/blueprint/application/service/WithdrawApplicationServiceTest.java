package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WithdrawApplicationServiceTest {

    private final LeasingProcess process = mock(LeasingProcess.class);
    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final WithdrawApplicationService underTest = new WithdrawApplicationService(process, repository);

    @Test
    void withdrawCorrelatesTheMessageAndPersistsTheWithdrawnStatus() {

        // given: a handed-over application
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        LeasingApplication application = testLeasingApplication().id(id).status(LeasingStatus.HANDED_OVER).build();
        when(repository.findById(id)).thenReturn(Optional.of(application));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // when: the application is withdrawn
        underTest.withdraw(id);

        // then: the message is correlated and the application is persisted with WITHDRAWN
        verify(repository).findById(id);
        verify(process).correlateApplicationWithdrawn(id);
        verify(repository).save(argThat(saved -> saved.status() == LeasingStatus.WITHDRAWN));
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void withdrawDoesNotPersistWhenCorrelationFails() {

        // given: a known application and a correlation that throws
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174001"));
        LeasingApplication application = testLeasingApplication().id(id).status(LeasingStatus.HANDED_OVER).build();
        when(repository.findById(id)).thenReturn(Optional.of(application));
        doThrow(new RuntimeException("no token")).when(process).correlateApplicationWithdrawn(id);

        // when / then: the exception propagates and nothing is persisted
        assertThatThrownBy(() -> underTest.withdraw(id))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("no token");
        verify(repository).findById(id);
        verify(process).correlateApplicationWithdrawn(id);
        verify(repository, never()).save(any());
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void withdrawFailsForAnActiveLeasingWithoutCorrelating() {

        // given: a leasing whose withdrawal period has ended
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174002"));
        when(repository.findById(id))
                .thenReturn(Optional.of(testLeasingApplication().id(id).status(LeasingStatus.ACTIVE).build()));

        // when / then: the withdrawal is refused, which the REST adapter maps to 409, before it reaches the engine
        assertThatThrownBy(() -> underTest.withdraw(id))
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + id + " cannot move from ACTIVE to WITHDRAWN");
        verify(repository).findById(id);
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void withdrawFailsForAnUnknownApplicationWithoutCorrelating() {

        // given: no application is stored under the id
        ApplicationId unknownId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"));
        when(repository.findById(unknownId)).thenReturn(Optional.empty());

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404,
        // before the withdrawal reaches the engine
        assertThatThrownBy(() -> underTest.withdraw(unknownId))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessage("Unknown application " + unknownId);
        verify(repository).findById(unknownId);
        verifyNoMoreInteractions(process, repository);
    }
}
