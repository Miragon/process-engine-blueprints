package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SignContractUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class SignContractService(
    private val process: LeasingProcess,
    private val repository: LeasingApplicationRepository,
) : SignContractUseCase {

    /** Looks the application up first, so an unknown id fails as such before the engine is asked. */
    override fun signContract(id: ApplicationId) {
        repository.findById(id) ?: throw ApplicationNotFoundException(id)
        process.correlateContractSigned(id)
    }
}
