package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.ContractPort;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CancelContractServiceTest {

    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final ContractPort contract = mock(ContractPort.class);
    private final ProcessedOperationRepository processedOperations = mock(ProcessedOperationRepository.class);
    private final OperationId operationId = new OperationId("operation-1");
    private final CancelContractService underTest = new CancelContractService(repository, contract, processedOperations);

    @Test
    @DisplayName("cancelContract revokes the contract recorded on the application")
    void cancelContractRevokesTheContractRecordedOnTheApplication() {

        // given: an application that already carries an issued contract
        LeasingApplication application = testLeasingApplication().contractId(new ContractId("CONTRACT-1")).build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));

        // when: the contract is cancelled as part of the compensation
        underTest.cancelContract(application.id(), operationId);

        // then: the recorded contract id is revoked in the contract system
        verify(repository).findById(application.id());
        verify(contract).revokeContract(new ContractId("CONTRACT-1"));
        verify(processedOperations).save(operationId);
        verifyNoMoreInteractions(repository, contract);
    }

    @Test
    @DisplayName("cancelContract fails when the application is unknown")
    void cancelContractFailsWhenTheApplicationIsUnknown() {

        // given: an id the repository cannot resolve
        ApplicationId id = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000");
        when(repository.findById(id)).thenReturn(Optional.empty());

        // when/then: cancellation fails and no contract is touched
        assertThatThrownBy(() -> underTest.cancelContract(id, operationId))
            .isInstanceOf(ApplicationNotFoundException.class);
        verify(repository).findById(id);
        verifyNoMoreInteractions(repository, contract);
    }

    @Test
    @DisplayName("cancelContract fails when no contract was issued for the application")
    void cancelContractFailsWhenNoContractWasIssuedForTheApplication() {

        // given: an application that never received a contract
        LeasingApplication application = testLeasingApplication().contractId(null).build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));

        // when/then: cancellation fails and no contract is touched
        assertThatThrownBy(() -> underTest.cancelContract(application.id(), operationId))
            .isInstanceOf(ContractNotIssuedException.class);
        verify(repository).findById(application.id());
        verifyNoMoreInteractions(repository, contract);
    }

    @Test
    @DisplayName("cancelContract repeats no work for an operation that was carried out before")
    void cancelContractRepeatsNoWorkForAnOperationThatWasCarriedOutBefore() {

        // given: an earlier delivery of the job already carried out the operation
        when(processedOperations.exists(operationId)).thenReturn(true);

        // when: the job is delivered again
        underTest.cancelContract(new ApplicationId(UUID.randomUUID()), operationId);

        // then: no port is called and the operation is not recorded again
        verify(processedOperations, never()).save(any());
        verifyNoInteractions(repository, contract);
    }
}
