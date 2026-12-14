package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class SelectAlternativeService(
    private val repository: LeasingApplicationRepository,
    private val bikePortfolio: BikePortfolioRepository,
    private val process: LeasingProcess,
) : SelectAlternativeUseCase {

    override fun selectAlternative(command: SelectAlternativeUseCase.Command) {
        val application = repository.findById(command.applicationId) ?: throw ApplicationNotFoundException(command.applicationId)
        val alternativeBike = command.bikeId
        if (command.alternativeFound && alternativeBike != null) {
            require(bikePortfolio.findByBikeId(alternativeBike) != null) { "Unknown bike ${alternativeBike.value}" }
            repository.save(application.selectAlternative(alternativeBike))
        }
        process.completeAlternativeClarification(
            id = command.applicationId,
            alternativeFound = command.alternativeFound,
        )
    }
}
