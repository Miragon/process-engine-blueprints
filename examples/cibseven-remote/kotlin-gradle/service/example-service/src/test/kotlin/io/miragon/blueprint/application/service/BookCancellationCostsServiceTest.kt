package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class BookCancellationCostsServiceTest {

    private val bikeDealer = mockk<BikeDealerPort>()
    private val processedOperations = mockk<ProcessedOperationRepository>(relaxed = true)
    private val operationId = OperationId("operation-1")
    private val underTest = BookCancellationCostsService(bikeDealer = bikeDealer, processedOperations = processedOperations)

    @Test
    fun `bookCosts delegates the cost booking to the dealer`() {

        // given: a placed order
        val orderId = OrderId("ORDER-900")
        every { bikeDealer.bookCancellationCosts(orderId) } just Runs

        // when: the costs are booked
        underTest.bookCosts(orderId, operationId)

        // then: the dealer out-port books the cancellation costs
        verify { bikeDealer.bookCancellationCosts(orderId) }
        verify { processedOperations.save(operationId) }
        confirmVerified(bikeDealer)
    }

    @Test
    fun `bookCosts repeats no work for an operation that was carried out before`() {

        // given: an earlier delivery of the job already carried out the operation
        every { processedOperations.exists(operationId) } returns true

        // when: the job is delivered again
        underTest.bookCosts(OrderId("ORDER-1"), operationId)

        // then: no port is called and the operation is not recorded again
        verify(exactly = 0) { processedOperations.save(any()) }
        confirmVerified(bikeDealer)
    }
}
