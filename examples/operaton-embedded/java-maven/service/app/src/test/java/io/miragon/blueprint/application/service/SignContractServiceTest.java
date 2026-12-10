package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignContractServiceTest {

    private final LeasingProcess process = mock(LeasingProcess.class);
    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final SignContractService underTest = new SignContractService(process, repository);

    @Test
    void signContractCorrelatesTheContractSignedMessage() {

        // given: a known application whose contract was issued
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        when(repository.findById(id))
                .thenReturn(Optional.of(testLeasingApplication().id(id).contractId(new ContractId("CONTRACT-1")).build()));

        // when: the contract is signed
        underTest.signContract(id);

        // then: the contract-signed message is correlated for that application
        verify(repository).findById(id);
        verify(process).correlateContractSigned(id);
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void signContractRefusesAStatusWithoutAContractToSignWithoutCorrelating() {

        // given: an application whose bike is already ordered
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        when(repository.findById(id)).thenReturn(Optional.of(testLeasingApplication()
                .id(id).status(LeasingStatus.ORDERED).contractId(new ContractId("CONTRACT-1")).build()));

        // when / then: signing fails with a TransitionNotAllowedException, which the REST adapter maps to 409
        assertThatThrownBy(() -> underTest.signContract(id))
                .isInstanceOf(TransitionNotAllowedException.class);
        verify(repository).findById(id);
        verifyNoMoreInteractions(process, repository);
    }

    @Test
    void signContractFailsForAnUnknownApplicationWithoutCorrelating() {

        // given: no application is stored under the id
        ApplicationId unknownId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"));
        when(repository.findById(unknownId)).thenReturn(Optional.empty());

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404
        assertThatThrownBy(() -> underTest.signContract(unknownId))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessage("Unknown application " + unknownId);
        verify(repository).findById(unknownId);
        verifyNoMoreInteractions(process, repository);
    }
}
