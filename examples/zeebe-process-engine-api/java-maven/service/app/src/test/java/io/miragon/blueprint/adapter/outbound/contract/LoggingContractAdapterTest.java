package io.miragon.blueprint.adapter.outbound.contract;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ContractId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LoggingContractAdapterTest {

    private final LoggingContractAdapter underTest = new LoggingContractAdapter();

    @Test
    @DisplayName("issueContract returns the first contract when it is issued again for the same application")
    void issueContractReturnsTheFirstContractWhenItIsIssuedAgainForTheSameApplication() {
        // given: an application / when: its contract is issued twice
        ContractId first = underTest.issueContract(testLeasingApplication().build().id());
        ContractId second = underTest.issueContract(testLeasingApplication().build().id());
        // then: the contract system deduplicates the call and answers with the contract it issued first
        assertThat(first.value()).startsWith("CONTRACT-");
        assertThat(second).isEqualTo(first);
    }

    @Test
    @DisplayName("issueContract issues a contract of its own for another application")
    void issueContractIssuesAContractOfItsOwnForAnotherApplication() {
        // given: the contract of one application
        ContractId first = underTest.issueContract(testLeasingApplication().build().id());
        // when: the contract of another application is issued
        ContractId other = underTest.issueContract(ApplicationId.of("123e4567-e89b-12d3-a456-426614174001"));
        // then: it gets its own reference
        assertThat(other).isNotEqualTo(first);
    }

    @Test
    @DisplayName("revokeContract logs without error")
    void revokeContractLogsWithoutError() {
        // given: an issued contract / when-then: revoking it runs without error
        assertThatCode(() -> underTest.revokeContract(new ContractId("CONTRACT-1"))).doesNotThrowAnyException();
    }
}
