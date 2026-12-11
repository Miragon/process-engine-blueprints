package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.camunda.client.api.command.ClientException
import io.camunda.client.api.response.ActivatedJob
import io.camunda.client.api.worker.JobClient
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.Errors
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import mu.KotlinLogging
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Orders the bike from the dealer. The task is deployed as its own retryable job (`retries="3"` on the
 * BPMN task definition), so on failure we do not just let the job die: we fail it with a fixed 10s
 * backoff and a decremented retry count. This is the Zeebe equivalent of Camunda 7's
 * `R3/PT10S` retry cycle — the countdown is visible in Operate and, once the retries hit 0, Zeebe
 * automatically raises an incident on `serviceTask_orderBike`. It powers the reproducible incident
 * demo (bike id `BIKE-FAIL`, see the `06-incident-demo` Bruno collection); the poison-id logic itself
 * lives in the simulated dealer, which throws. An out-of-stock bike is no failure: it is signalled to
 * the process as the BPMN error `bikeUnavailable`, which the error boundary event on the service task
 * catches. `autoComplete` is off so we own the complete/throw/fail decision explicitly. Only a failure of the use
 * case fails the job: a command that does not reach Zeebe is logged (see [report]). The worker needs no
 * operation log: the order id has to reach the process on every delivery, and `OrderBikeService` returns the
 * stored order when the job is delivered again.
 */
@Component
class OrderBikeWorker(
    private val useCase: OrderBikeUseCase,
) {

    private val log = KotlinLogging.logger {}

    private val retryBackoff: Duration = Duration.ofSeconds(10)

    @JobWorker(type = ServiceTasks.MIRAVELO_ORDER_BIKE, autoComplete = [false])
    fun handle(client: JobClient, job: ActivatedJob, @Variable applicationId: String, @Variable bikeId: String) {
        val response = try {
            useCase.orderBike(ApplicationId.of(applicationId), BikeId(bikeId))
        } catch (e: RuntimeException) {
            // Incident demo: the dealer "outage" throws. Fail the job with one fewer retry and a 10s
            // backoff so the retries count down visibly; at 0 retries Zeebe raises the incident.
            report(job) { fail(client, job, e) }
            return
        }
        when (response) {
            is Response.Ordered -> report(job) { complete(client, job, response.orderId) }
            // Leaving the task through the error boundary event registers no order compensation.
            Response.Unavailable -> report(job) { throwBikeUnavailable(client, job, bikeId) }
        }
    }

    private fun complete(client: JobClient, job: ActivatedJob, orderId: OrderId) {
        client.newCompleteCommand(job)
            .variables(mapOf(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.value to orderId.value))
            .send()
            .join()
    }

    private fun throwBikeUnavailable(client: JobClient, job: ActivatedJob, bikeId: String) {
        client.newThrowErrorCommand(job)
            .errorCode(Errors.BIKE_UNAVAILABLE.code)
            .errorMessage("Bike $bikeId is not available at the dealer")
            .send()
            .join()
    }

    private fun fail(client: JobClient, job: ActivatedJob, e: RuntimeException) {
        client.newFailCommand(job)
            .retries(job.retries - 1)
            .retryBackoff(retryBackoff)
            .errorMessage(e.message)
            .send()
            .join()
    }

    /**
     * The work is done once the use case returned; a command the engine did not take must not fail the job and
     * spend a retry on work that succeeded. The job times out, Zeebe hands it out again, and the guards of the
     * use case answer the repeated delivery.
     */
    private fun report(job: ActivatedJob, command: () -> Unit) {
        try {
            command()
        } catch (e: ClientException) {
            log.warn(e) { "Could not report job ${job.key} to Zeebe; it is delivered again once it times out" }
        }
    }
}
