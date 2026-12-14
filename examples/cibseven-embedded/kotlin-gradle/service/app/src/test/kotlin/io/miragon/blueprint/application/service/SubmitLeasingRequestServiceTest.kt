package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SubmitLeasingRequestUseCase
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.Bike
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class SubmitLeasingRequestServiceTest {

    private val repository = mockk<LeasingApplicationRepository>()
    private val bikePortfolio = mockk<BikePortfolioRepository>()
    private val process = mockk<LeasingProcess>()
    private val clock = Clock.fixed(Instant.parse("2024-01-15T10:30:00Z"), ZoneOffset.UTC)
    private val underTest =
        SubmitLeasingRequestService(
            repository = repository,
            bikePortfolio = bikePortfolio,
            process = process,
            clock = clock,
        )

    @Test
    fun `submit persists a received application for a catalogue bike and starts the process`() {

        // given: a leasing-request command for a bike of the catalogue and stubbed out-ports
        val command = commandFor(BikeId("BIKE-900"), monthlyNetIncome = 3500.0)
        every { bikePortfolio.findByBikeId(BikeId("BIKE-900")) } returns Bike(BikeId("BIKE-900"), "Gravel Explorer 900")
        every { repository.save(any()) } answers { firstArg() }
        every { process.submitRequest(any()) } just Runs

        // when: the use case is invoked
        val id = underTest.submit(command)

        // then: the bike is looked up, not written; a RECEIVED application referencing it is saved, and the process starts
        verify { bikePortfolio.findByBikeId(BikeId("BIKE-900")) }
        verify {
            repository.save(
                match {
                    it.id == id &&
                        it.status == LeasingStatus.RECEIVED &&
                        it.bikeId == BikeId("BIKE-900") &&
                        it.createdAt == LocalDateTime.now(clock)
                },
            )
        }
        verify { process.submitRequest(match { it.id == id }) }
        confirmVerified(repository, bikePortfolio, process)
    }

    @Test
    fun `submit refuses an unknown bike before anything is persisted or started`() {

        // given: a leasing-request command for a bike the catalogue does not know
        val command = commandFor(BikeId("BIKE-UNKNOWN"), monthlyNetIncome = 3500.0)
        every { bikePortfolio.findByBikeId(BikeId("BIKE-UNKNOWN")) } returns null

        // when / then: the request is refused, and neither the application nor the process is touched
        assertThatThrownBy { underTest.submit(command) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unknown bike BIKE-UNKNOWN")
        verify { bikePortfolio.findByBikeId(BikeId("BIKE-UNKNOWN")) }
        confirmVerified(repository, bikePortfolio, process)
    }

    @Test
    fun `submit rejects a request without income and starts no process`() {

        // given: a leasing-request command without any income
        val command = commandFor(BikeId("BIKE-900"), monthlyNetIncome = 0.0)
        every { bikePortfolio.findByBikeId(BikeId("BIKE-900")) } returns Bike(BikeId("BIKE-900"), "Gravel Explorer 900")

        // when / then: the request is refused before anything is persisted or started
        assertThatThrownBy { underTest.submit(command) }.isInstanceOf(IllegalArgumentException::class.java)
        verify(exactly = 0) { repository.save(any()) }
        verify(exactly = 0) { process.submitRequest(any()) }
    }

    private fun commandFor(bikeId: BikeId, monthlyNetIncome: Double) =
        SubmitLeasingRequestUseCase.Command(
            customerName = CustomerName("John Doe"),
            email = Email("john.doe@test.com"),
            age = 35,
            monthlyNetIncome = monthlyNetIncome,
            bikeId = bikeId,
        )
}
