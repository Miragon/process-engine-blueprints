package io.miragon.blueprint.domain.operation

import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class OperationIdTest {

    @Test
    fun `of an application joins application, element and element instance`() {
        // given
        val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))

        // when
        val operationId = OperationId.of(applicationId, "serviceTask_sendContract", 42L)

        // then
        assertThat(operationId.value).isEqualTo("123e4567-e89b-12d3-a456-426614174000-serviceTask_sendContract-42")
    }

    @Test
    fun `of an order joins order, element and element instance`() {
        // when
        val operationId = OperationId.of(OrderId("ORDER-1"), "serviceTask_bookCosts", 42L)

        // then
        assertThat(operationId.value).isEqualTo("ORDER-1-serviceTask_bookCosts-42")
    }
}
