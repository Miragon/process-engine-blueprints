package io.miragon.blueprint.adapter.inbound.zeebe

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker
import dev.bpmcrafters.processengine.worker.Variable
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Activates the leasing once the withdrawal period has elapsed: `serviceTask_activateLeasing` runs
 * just before `endEvent_leasingActive` and flips the read model to ACTIVE. This is the Zeebe
 * counterpart of the embedded engine's activate-leasing delegate on the `miravelo.leasingActivated`
 * message end event — Zeebe has no delegate-on-end-event, so the side effect lives in a job worker on
 * a dedicated service task instead.
 */
@Component
class ActivateLeasingWorker(
    private val useCase: ActivateLeasingUseCase,
) {

    @Transactional
    @ProcessEngineWorker(topic = ServiceTasks.MIRAVELO_ACTIVATE_LEASING)
    fun handle(@Variable applicationId: String) {
        useCase.activate(ApplicationId.of(applicationId))
    }
}
