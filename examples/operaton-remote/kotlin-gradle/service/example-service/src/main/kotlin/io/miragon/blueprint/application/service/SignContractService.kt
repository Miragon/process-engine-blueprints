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

    /**
     * Looks the application up and checks that its contract can be signed first, so an unknown id or a status
     * without a contract to sign fails before the engine is asked.
     */
    override fun signContract(id: ApplicationId) {
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        application.checkContractCanBeSigned()
        process.correlateContractSigned(id)
    }
}
