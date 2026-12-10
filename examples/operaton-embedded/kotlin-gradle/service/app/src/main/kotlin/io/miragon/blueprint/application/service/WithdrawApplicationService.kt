package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.WithdrawApplicationUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class WithdrawApplicationService(
    private val process: LeasingProcess,
    private val repository: LeasingApplicationRepository,
) : WithdrawApplicationUseCase {

    /**
     * Looks the application up and moves it to WITHDRAWN first, so an unknown id or a status that cannot
     * be withdrawn fails before the engine is asked. Then correlates the withdrawal and stores the new
     * status, so the UI shows the state change right away. The actual cancellation runs asynchronously in
     * the process (it may park on a return-clarification task) and reaches the terminal CANCELLED only
     * once it completes.
     */
    override fun withdraw(id: ApplicationId) {
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        val withdrawnApplication = application.withdraw()
        process.correlateApplicationWithdrawn(id)
        repository.save(withdrawnApplication)
    }
}
