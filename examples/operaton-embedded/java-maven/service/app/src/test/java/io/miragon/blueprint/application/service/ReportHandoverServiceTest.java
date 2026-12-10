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

class ReportHandoverServiceTest {

    private final LeasingProcess process = mock(LeasingProcess.class);
    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final ReportHandoverService underTest = new ReportHandoverService(process, repository);

    @Test
    void reportHandoverCorrelatesTheMessageAndPersistsTheHandedOverStatus() {

        // given: an ordered application
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        LeasingApplication application = testLeasingApplication().id(id).status(LeasingStatus.ORDERED).build();
        when(repository.findById(id)).thenReturn(Optional.of(application));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // when: the handover is reported
        underTest.reportHandover(id);

        // then: the message is correlated and the application is persisted with HANDED_OVER
        verify(repository).findById(id);
        verify(process).correlateHandoverReported(id);
        verify(repository).save(argThat(saved -> saved.status() == LeasingStatus.HANDED_OVER));
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void reportHandoverDoesNotPersistWhenCorrelationFails() {

        // given: a known application and a correlation that throws
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174001"));
        LeasingApplication application = testLeasingApplication().id(id).status(LeasingStatus.ORDERED).build();
        when(repository.findById(id)).thenReturn(Optional.of(application));
        doThrow(new RuntimeException("no token")).when(process).correlateHandoverReported(id);

        // when / then: the exception propagates and nothing is persisted
        assertThatThrownBy(() -> underTest.reportHandover(id))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("no token");
        verify(repository).findById(id);
        verify(process).correlateHandoverReported(id);
        verify(repository, never()).save(any());
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void reportHandoverFailsForABikeThatIsNotOrderedWithoutCorrelating() {

        // given: an application whose bike has not been ordered yet
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174002"));
        when(repository.findById(id))
                .thenReturn(Optional.of(testLeasingApplication().id(id).status(LeasingStatus.RECEIVED).build()));

        // when / then: the handover is refused, which the REST adapter maps to 409, before it reaches the engine
        assertThatThrownBy(() -> underTest.reportHandover(id))
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + id + " cannot move from RECEIVED to HANDED_OVER");
        verify(repository).findById(id);
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void reportHandoverFailsForAnUnknownApplicationWithoutCorrelating() {

        // given: no application is stored under the id
        ApplicationId unknownId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"));
        when(repository.findById(unknownId)).thenReturn(Optional.empty());

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404,
        // before the handover reaches the engine
        assertThatThrownBy(() -> underTest.reportHandover(unknownId))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessage("Unknown application " + unknownId);
        verify(repository).findById(unknownId);
        verifyNoMoreInteractions(process, repository);
    }
}
