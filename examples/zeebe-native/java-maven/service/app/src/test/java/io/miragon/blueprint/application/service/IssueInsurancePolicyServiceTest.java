package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.outbound.InsurancePort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IssueInsurancePolicyServiceTest {

    private final InsurancePort insurance = mock(InsurancePort.class);
    private final ProcessedOperationRepository processedOperations = mock(ProcessedOperationRepository.class);
    private final OperationId operationId = new OperationId("operation-1");
    private final IssueInsurancePolicyService underTest = new IssueInsurancePolicyService(insurance, processedOperations);

    @Test
    @DisplayName("issuePolicy delegates to the insurer")
    void issuePolicyDelegatesToTheInsurer() {
        // given: an eligible application
        LeasingApplication application = testLeasingApplication().build();
        // when: the policy is issued
        underTest.issuePolicy(application.id(), operationId);
        // then: the insurance out-port binds the policy
        verify(insurance).issuePolicy(application.id());
        verify(processedOperations).save(operationId);
        verifyNoMoreInteractions(insurance);
    }

    @Test
    @DisplayName("issuePolicy repeats no work for an operation that was carried out before")
    void issuePolicyRepeatsNoWorkForAnOperationThatWasCarriedOutBefore() {

        // given: an earlier delivery of the job already carried out the operation
        when(processedOperations.exists(operationId)).thenReturn(true);

        // when: the job is delivered again
        underTest.issuePolicy(new ApplicationId(UUID.randomUUID()), operationId);

        // then: no port is called and the operation is not recorded again
        verify(processedOperations, never()).save(any());
        verifyNoInteractions(insurance);
    }
}
