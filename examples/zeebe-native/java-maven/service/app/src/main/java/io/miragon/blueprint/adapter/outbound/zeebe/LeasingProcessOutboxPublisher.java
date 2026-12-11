package io.miragon.blueprint.adapter.outbound.zeebe;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.command.ClientException;
import io.camunda.client.api.command.ClientHttpException;
import io.camunda.client.api.command.ClientStatusException;
import io.grpc.Status;
import io.namastack.outbox.annotation.OutboxFallbackHandler;
import io.namastack.outbox.annotation.OutboxHandler;
import io.namastack.outbox.handler.OutboxFailureContext;
import io.namastack.outbox.handler.OutboxFallbackDisposition;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Sends the engine commands that {@link LeasingProcessAdapter} scheduled, once their transaction has
 * committed. namastack-outbox calls {@link #send} for every record, in the order of their application, and repeats
 * a command that fails until its retries are spent.
 *
 * <p>A repeated command must not act twice. A message carries the id {@code <applicationId>-<messageName>}, and
 * Zeebe refuses a second message with that id while the first one is buffered: ALREADY_EXISTS means it was
 * delivered. A user task that is gone (NOT_FOUND) was completed by an earlier attempt. Every other error is thrown,
 * so the outbox tries again.
 *
 * <p>Zeebe has no business key: the application id is the correlation key of every message.
 */
@Component
public class LeasingProcessOutboxPublisher {

    /**
     * How long Zeebe buffers a message no subscription is waiting for yet. It counts from the publication, so the
     * outbox sending later does not shorten it; it is also how long Zeebe recognises a repeated message id.
     */
    private static final Duration MESSAGE_TIME_TO_LIVE = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(LeasingProcessOutboxPublisher.class);

    private final CamundaClient camundaClient;

    public LeasingProcessOutboxPublisher(CamundaClient camundaClient) {
        this.camundaClient = camundaClient;
    }

    /**
     * A command for the engine, stored as JSON in the outbox. namastack keeps the class name in
     * {@code record_type} to read the record back, so renaming or moving these classes strands the records still
     * waiting: let the outbox drain before such a change.
     */
    public sealed interface EngineCommand {

        String applicationId();

        record StartProcessByMessage(String applicationId, String messageName, Map<String, Object> variables)
                implements EngineCommand {
        }

        record PublishMessage(String applicationId, String messageName) implements EngineCommand {
        }

        record CompleteUserTask(String applicationId, long userTaskKey, Map<String, Object> variables)
                implements EngineCommand {
        }
    }

    @OutboxHandler(id = "zeebe-engine-command")
    public void send(EngineCommand command) {
        switch (command) {
            case EngineCommand.StartProcessByMessage start ->
                    publish(start.applicationId(), start.messageName(), start.variables());
            case EngineCommand.PublishMessage message ->
                    publish(message.applicationId(), message.messageName(), Map.of());
            case EngineCommand.CompleteUserTask completion -> complete(completion);
        }
    }

    /** Leaves the record FAILED, so the later commands of the application wait until an operator steps in. */
    @OutboxFallbackHandler(disposition = OutboxFallbackDisposition.FAIL)
    public void giveUp(EngineCommand command, OutboxFailureContext failure) {
        log.error("Gave up sending {} after {} attempts; the later commands of application {} wait for it",
                command, failure.getFailureCount(), command.applicationId(), failure.getLastFailure());
    }

    private void publish(String applicationId, String messageName, Map<String, Object> variables) {
        try {
            camundaClient.newPublishMessageCommand()
                    .messageName(messageName)
                    .correlationKey(applicationId)
                    .messageId(applicationId + "-" + messageName)
                    .variables(variables)
                    .timeToLive(MESSAGE_TIME_TO_LIVE)
                    .send()
                    .join();
        } catch (ClientException exception) {
            if (!isRejectedAs(exception, Status.Code.ALREADY_EXISTS, HttpStatus.CONFLICT)) {
                throw exception;
            }
            log.info("Message {} of application {} was published before", messageName, applicationId);
        }
    }

    private void complete(EngineCommand.CompleteUserTask command) {
        try {
            camundaClient.newCompleteUserTaskCommand(command.userTaskKey())
                    .variables(command.variables())
                    .send()
                    .join();
        } catch (ClientException exception) {
            if (!isRejectedAs(exception, Status.Code.NOT_FOUND, HttpStatus.NOT_FOUND)) {
                throw exception;
            }
            log.info("User task {} of application {} was completed before",
                    command.userTaskKey(), command.applicationId());
        }
    }

    private static boolean isRejectedAs(ClientException exception, Status.Code grpcCode, HttpStatus httpStatus) {
        return switch (exception) {
            case ClientStatusException status -> status.getStatusCode() == grpcCode;
            case ClientHttpException http -> http.code() == httpStatus.value();
            default -> false;
        };
    }
}
