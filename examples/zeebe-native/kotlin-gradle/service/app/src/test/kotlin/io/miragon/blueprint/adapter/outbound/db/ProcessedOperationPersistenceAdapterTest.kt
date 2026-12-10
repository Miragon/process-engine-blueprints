package io.miragon.blueprint.adapter.outbound.db

import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles

@DataJpaTest
@ActiveProfiles("test")
@Import(ProcessedOperationPersistenceAdapter::class)
class ProcessedOperationPersistenceAdapterTest {

    @Autowired
    private lateinit var underTest: ProcessedOperationPersistenceAdapter

    @Autowired
    private lateinit var entityManager: TestEntityManager

    @Test
    fun `a saved operation exists`() {
        // given
        val operationId = OperationId.of(OrderId("ORDER-1"), "serviceTask_bookCosts", 42L)

        // when: it is saved and looked up from a cleared persistence context
        underTest.save(operationId)
        entityManager.flush()
        entityManager.clear()

        // then
        assertThat(underTest.exists(operationId)).isTrue()
    }

    @Test
    fun `an operation that was never saved does not exist`() {
        // when / then
        assertThat(underTest.exists(OperationId("unknown"))).isFalse()
    }
}
