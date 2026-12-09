package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.GetPendingClarificationsQuery
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.TaskInboxPort
import io.miragon.blueprint.domain.leasing.PendingClarification
import mu.KotlinLogging
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetPendingClarificationsService(
    private val taskInbox: TaskInboxPort,
    private val repository: LeasingApplicationRepository,
    private val bikePortfolio: BikePortfolioRepository,
) : GetPendingClarificationsQuery {

    private val log = KotlinLogging.logger {}

    override fun pending(): List<PendingClarification> {
        val openTasks = taskInbox.findOpenClarifications()
        // Pair each open task with its application. A task without one means the engine and the read model
        // disagree: log it and leave the task out of the list.
        val cases = openTasks.mapNotNull { task ->
            val application = repository.findById(task.applicationId)
            if (application == null) {
                log.warn { "Open clarification task for application ${task.applicationId} has no leasing application; leaving it out of the list" }
            }
            application?.let { task to it }
        }
        val models = bikePortfolio
            .findAllByIds(cases.map { (_, application) -> application.bikeId })
            .associate { it.bikeId to it.model }
        return cases.map { (task, application) ->
            PendingClarification(
                applicationId = application.id,
                customerName = application.customerName,
                requestedBikeId = application.bikeId,
                requestedBikeModel = models[application.bikeId],
                waitingSince = task.waitingSince,
            )
        }
    }
}
