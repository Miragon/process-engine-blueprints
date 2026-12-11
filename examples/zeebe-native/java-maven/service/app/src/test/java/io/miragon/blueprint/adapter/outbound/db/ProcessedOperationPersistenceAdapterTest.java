package io.miragon.blueprint.adapter.outbound.db;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
@Import(ProcessedOperationPersistenceAdapter.class)
class ProcessedOperationPersistenceAdapterTest {

    @Autowired
    private ProcessedOperationPersistenceAdapter underTest;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("a saved operation exists")
    void aSavedOperationExists() {
        // given
        OperationId operationId = OperationId.of(new OrderId("ORDER-1"), "serviceTask_bookCosts", 42L);

        // when: it is saved and looked up from a cleared persistence context
        underTest.save(operationId);
        entityManager.flush();
        entityManager.clear();

        // then
        assertThat(underTest.exists(operationId)).isTrue();
    }

    @Test
    @DisplayName("an operation that was never saved does not exist")
    void anOperationThatWasNeverSavedDoesNotExist() {
        // when / then
        assertThat(underTest.exists(new OperationId("unknown"))).isFalse();
    }
}
