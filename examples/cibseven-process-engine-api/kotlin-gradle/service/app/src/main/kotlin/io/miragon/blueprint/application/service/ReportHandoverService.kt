package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.ReportHandoverUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ReportHandoverService(
    private val process: LeasingProcess,
    private val repository: LeasingApplicationRepository,
) : ReportHandoverUseCase {

    /**
     * Looks the application up and moves it to HANDED_OVER first, so an unknown id or a bike that is not
     * ordered fails before the engine is asked.
     */
    override fun reportHandover(id: ApplicationId) {
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        val handedOverApplication = application.reportHandover()
        process.correlateHandoverReported(id)
        repository.save(handedOverApplication)
    }
}
