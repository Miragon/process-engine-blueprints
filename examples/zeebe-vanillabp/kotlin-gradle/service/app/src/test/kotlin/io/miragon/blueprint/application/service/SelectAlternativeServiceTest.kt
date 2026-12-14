package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.Bike
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class SelectAlternativeServiceTest {

    private val repository = mockk<LeasingApplicationRepository>()
    private val bikePortfolio = mockk<BikePortfolioRepository>()
    private val process = mockk<LeasingProcess>()
    private val underTest =
        SelectAlternativeService(repository = repository, bikePortfolio = bikePortfolio, process = process)

    @Test
    fun `an accepted alternative from the catalogue points the application at it and completes the task`() {

        // given: an application whose requested bike was unavailable, and an alternative of the catalogue
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { bikePortfolio.findByBikeId(BikeId("BIKE-800")) } returns Bike(BikeId("BIKE-800"), "Carbon Road 800")
        every { repository.save(any()) } answers { firstArg() }
        every { process.completeAlternativeClarification(any(), any()) } just Runs

        // when: the alternative bike is selected
        underTest.selectAlternative(
            SelectAlternativeUseCase.Command(application.id, alternativeFound = true, bikeId = BikeId("BIKE-800")),
        )

        // then: the alternative is looked up, not written; the application points at it and the task is completed
        verify { repository.findById(application.id) }
        verify { bikePortfolio.findByBikeId(BikeId("BIKE-800")) }
        verify { repository.save(match { it.bikeId == BikeId("BIKE-800") }) }
        verify { process.completeAlternativeClarification(application.id, true) }
        confirmVerified(repository, bikePortfolio, process)
    }

    @Test
    fun `an accepted alternative that is not in the catalogue is refused without completing the task`() {

        // given: an application whose requested bike was unavailable, and a bike the catalogue does not know
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { bikePortfolio.findByBikeId(BikeId("BIKE-UNKNOWN")) } returns null

        // when / then: the decision is refused; the application is not changed and the task stays open
        val command =
            SelectAlternativeUseCase.Command(application.id, alternativeFound = true, bikeId = BikeId("BIKE-UNKNOWN"))
        assertThatThrownBy { underTest.selectAlternative(command) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unknown bike BIKE-UNKNOWN")
        verify { repository.findById(application.id) }
        verify { bikePortfolio.findByBikeId(BikeId("BIKE-UNKNOWN")) }
        confirmVerified(repository, bikePortfolio, process)
    }

    @Test
    fun `no alternative completes the user task without touching the bike`() {

        // given: an application whose requested bike was unavailable
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { process.completeAlternativeClarification(any(), any()) } just Runs

        // when: no alternative is found
        underTest.selectAlternative(SelectAlternativeUseCase.Command(application.id, alternativeFound = false))

        // then: neither the portfolio nor the application is touched, and the task is completed as declined
        verify { repository.findById(application.id) }
        verify { process.completeAlternativeClarification(application.id, false) }
        confirmVerified(repository, bikePortfolio, process)
    }

    @Test
    fun `an unknown application is refused by name before the portfolio or the process is touched`() {

        // given: an application the repository does not know
        val id = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000")
        every { repository.findById(id) } returns null
        val command = SelectAlternativeUseCase.Command(id, alternativeFound = true, bikeId = BikeId("BIKE-800"))

        // when / then: the selection is refused and the message names the application
        assertThatThrownBy { underTest.selectAlternative(command) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $id")
        verify { repository.findById(id) }
        confirmVerified(repository, bikePortfolio, process)
    }
}
