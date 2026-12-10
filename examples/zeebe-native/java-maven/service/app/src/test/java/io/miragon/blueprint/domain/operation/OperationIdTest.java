package io.miragon.blueprint.domain.operation;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OperationIdTest {

    @Test
    @DisplayName("of an application joins application, element and element instance")
    void ofAnApplicationJoinsApplicationElementAndElementInstance() {
        // given
        ApplicationId applicationId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));

        // when
        OperationId operationId = OperationId.of(applicationId, "serviceTask_sendContract", 42L);

        // then
        assertThat(operationId.value()).isEqualTo("123e4567-e89b-12d3-a456-426614174000-serviceTask_sendContract-42");
    }

    @Test
    @DisplayName("of an order joins order, element and element instance")
    void ofAnOrderJoinsOrderElementAndElementInstance() {
        // when
        OperationId operationId = OperationId.of(new OrderId("ORDER-1"), "serviceTask_bookCosts", 42L);

        // then
        assertThat(operationId.value()).isEqualTo("ORDER-1-serviceTask_bookCosts-42");
    }
}
