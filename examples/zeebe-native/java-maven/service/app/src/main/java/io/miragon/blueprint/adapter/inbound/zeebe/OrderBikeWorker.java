package io.miragon.blueprint.adapter.inbound.zeebe;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import io.camunda.client.api.command.ClientException;
import io.camunda.client.api.response.ActivatedJob;
import io.camunda.client.api.worker.JobClient;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Orders the bike from the dealer. The task is deployed as its own retryable job ({@code retries="3"} on the
 * BPMN task definition), so on failure we do not just let the job die: we fail it with a fixed 10s
 * backoff and a decremented retry count. This is the Zeebe equivalent of Camunda 7's
 * {@code R3/PT10S} retry cycle — the countdown is visible in Operate and, once the retries hit 0, Zeebe
 * automatically raises an incident on {@code serviceTask_orderBike}. It powers the reproducible incident
 * demo (bike id {@code BIKE-FAIL}, see the {@code 06-incident-demo} Bruno collection); the poison-id logic itself
 * lives in the simulated dealer, which throws. An out-of-stock bike is no failure: it is signalled to
 * the process as the BPMN error {@code bikeUnavailable}, which the error boundary event on the service task
 * catches. {@code autoComplete} is off so we own the complete/throw/fail decision explicitly. Only a failure of the use
 * case fails the job: a command that does not reach Zeebe is logged (see {@link #report}). The worker needs no
 * operation log: the order id has to reach the process on every delivery, and {@code OrderBikeService} returns the
 * stored order when the job is delivered again.
 */
@Component
public class OrderBikeWorker {

    private static final Logger log = LoggerFactory.getLogger(OrderBikeWorker.class);

    private final OrderBikeUseCase useCase;

    private final Duration retryBackoff = Duration.ofSeconds(10);

    public OrderBikeWorker(OrderBikeUseCase useCase) {
        this.useCase = useCase;
    }

    @JobWorker(type = ServiceTasks.MIRAVELO_ORDER_BIKE, autoComplete = false)
    public void handle(JobClient client, ActivatedJob job, @Variable String applicationId, @Variable String bikeId) {
        Response response;
        try {
            response = useCase.orderBike(ApplicationId.of(applicationId), new BikeId(bikeId));
        } catch (RuntimeException e) {
            // Incident demo: the dealer "outage" throws. Fail the job with one fewer retry and a 10s
            // backoff so the retries count down visibly; at 0 retries Zeebe raises the incident.
            report(job, () -> fail(client, job, e));
            return;
        }
        switch (response) {
            case Response.Ordered ordered -> report(job, () -> complete(client, job, ordered.orderId()));
            // Leaving the task through the error boundary event registers no order compensation.
            case Response.Unavailable() -> report(job, () -> throwBikeUnavailable(client, job, bikeId));
        }
    }

    private void complete(JobClient client, ActivatedJob job, OrderId orderId) {
        client.newCompleteCommand(job)
            .variables(Map.of(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.getValue(), orderId.value()))
            .send()
            .join();
    }

    private void throwBikeUnavailable(JobClient client, ActivatedJob job, String bikeId) {
        client.newThrowErrorCommand(job)
            .errorCode(Errors.BIKE_UNAVAILABLE.getCode())
            .errorMessage("Bike " + bikeId + " is not available at the dealer")
            .send()
            .join();
    }

    private void fail(JobClient client, ActivatedJob job, RuntimeException e) {
        client.newFailCommand(job)
            .retries(job.getRetries() - 1)
            .retryBackoff(retryBackoff)
            .errorMessage(e.getMessage())
            .send()
            .join();
    }

    /**
     * The work is done once the use case returned; a command the engine did not take must not fail the job and
     * spend a retry on work that succeeded. The job times out, Zeebe hands it out again, and the guards of the
     * use case answer the repeated delivery.
     */
    private void report(ActivatedJob job, Runnable command) {
        try {
            command.run();
        } catch (ClientException e) {
            log.warn("Could not report job {} to Zeebe; it is delivered again once it times out", job.getKey(), e);
        }
    }
}
