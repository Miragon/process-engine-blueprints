package io.miragon.blueprint.adapter.outbound.contract

import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ContractId
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.Test

class LoggingContractAdapterTest {

    private val underTest = LoggingContractAdapter()

    @Test
    fun `issueContract returns the first contract when it is issued again for the same application`() {
        // given: an application / when: its contract is issued twice
        val first = underTest.issueContract(testLeasingApplication().id)
        val second = underTest.issueContract(testLeasingApplication().id)
        // then: the contract system deduplicates the call and answers with the contract it issued first
        assertThat(first.value).startsWith("CONTRACT-")
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `issueContract issues a contract of its own for another application`() {
        // given: the contract of one application
        val first = underTest.issueContract(testLeasingApplication().id)
        // when: the contract of another application is issued
        val other = underTest.issueContract(ApplicationId.of("123e4567-e89b-12d3-a456-426614174001"))
        // then: it gets its own reference
        assertThat(other).isNotEqualTo(first)
    }

    @Test
    fun `revokeContract logs without error`() {
        // given: an issued contract / when-then: revoking it runs without error
        assertThatCode { underTest.revokeContract(ContractId("CONTRACT-1")) }.doesNotThrowAnyException()
    }
}
