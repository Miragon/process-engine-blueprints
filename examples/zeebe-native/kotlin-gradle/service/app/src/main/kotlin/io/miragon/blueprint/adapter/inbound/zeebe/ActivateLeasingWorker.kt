package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Component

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
    private val operations: IdempotentOperationExecutor,
) {

    @JobWorker(type = ServiceTasks.MIRAVELO_ACTIVATE_LEASING)
    fun handle(job: ActivatedJob, @Variable applicationId: String) {
        val id = ApplicationId.of(applicationId)
        operations.runOnce(OperationId.of(id, job.elementId, job.elementInstanceKey)) { useCase.activate(id) }
    }
}
