package io.miragon.blueprint.adapter.outbound.zeebe;

import dev.bpmcrafters.processengineapi.correlation.CorrelateMessageCmd;
import dev.bpmcrafters.processengineapi.correlation.Correlation;
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi;
import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import io.namastack.outbox.annotation.OutboxFallbackHandler;
import io.namastack.outbox.annotation.OutboxHandler;
import io.namastack.outbox.handler.OutboxFailureContext;
import io.namastack.outbox.handler.OutboxFallbackDisposition;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Sends the engine commands that {@link LeasingProcessAdapter} scheduled to Camunda 8 / Zeebe through the
 * process-engine-api, once their transaction has committed. namastack-outbox calls {@link #send} for every record, in
 * the order of their application, and repeats a command that fails until its retries are spent.
 *
 * <p>Zeebe has no business key, so the application id travels as a process variable and is the correlation key of
 * every message. The process-engine-api carries no message id, so Zeebe cannot recognise a repeated message: a start
 * or a message whose first attempt did reach the engine is published again on a retry. A user task whose completion
 * fails and that has left the {@link UserTaskSupport} pool was completed before, by an earlier attempt or by the
 * process moving on.
 */
@Component
public class LeasingProcessOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(LeasingProcessOutboxPublisher.class);

    private final StartProcessApi startProcessApi;
    private final CorrelationApi correlationApi;
    private final UserTaskSupport userTaskSupport;
    private final UserTaskCompletionApi userTaskCompletionApi;

    public LeasingProcessOutboxPublisher(
            StartProcessApi startProcessApi,
            CorrelationApi correlationApi,
            UserTaskSupport userTaskSupport,
            UserTaskCompletionApi userTaskCompletionApi) {
        this.startProcessApi = startProcessApi;
        this.correlationApi = correlationApi;
        this.userTaskSupport = userTaskSupport;
        this.userTaskCompletionApi = userTaskCompletionApi;
    }

    /**
     * A command for the engine, stored as JSON in the outbox. namastack keeps the class name in {@code record_type}
     * to read the record back, so renaming or moving these classes strands the records still waiting: let the outbox
     * drain before such a change.
     */
    public sealed interface EngineCommand {

        String applicationId();

        record StartProcessByMessage(String applicationId, String messageName, Map<String, Object> variables)
                implements EngineCommand {
        }

        record CorrelateMessage(String applicationId, String messageName) implements EngineCommand {
        }

        record CompleteUserTask(String applicationId, String taskId, Map<String, Object> variables)
                implements EngineCommand {
        }
    }

    @OutboxHandler(id = "process-engine-api-command")
    public void send(EngineCommand command) {
        switch (command) {
            case EngineCommand.StartProcessByMessage start -> start(start);
            case EngineCommand.CorrelateMessage message -> correlate(message);
            case EngineCommand.CompleteUserTask completion -> complete(completion);
        }
    }

    /** Leaves the record FAILED, so the later commands of the application wait until an operator steps in. */
    @OutboxFallbackHandler(disposition = OutboxFallbackDisposition.FAIL)
    public void giveUp(EngineCommand command, OutboxFailureContext failure) {
        log.error("Gave up sending {} after {} attempts; the later commands of application {} wait for it",
                command, failure.getFailureCount(), command.applicationId(), failure.getLastFailure());
    }

    private void start(EngineCommand.StartProcessByMessage command) {
        startProcessApi.startProcess(new StartProcessByMessageCmd(command.messageName(), command.variables())).join();
        log.info("Started the leasing process for application {}", command.applicationId());
    }

    private void correlate(EngineCommand.CorrelateMessage command) {
        correlationApi.correlateMessage(new CorrelateMessageCmd(
                        command.messageName(), Map.of(), Correlation.withKey(command.applicationId()), Map.of()))
                .join();
        log.info("Published '{}' for application {}", command.messageName(), command.applicationId());
    }

    private void complete(EngineCommand.CompleteUserTask command) {
        try {
            userTaskCompletionApi.completeTask(new CompleteTaskCmd(command.taskId(), command.variables())).join();
            log.info("Completed task {} of application {}", command.taskId(), command.applicationId());
        } catch (RuntimeException exception) {
            if (userTaskSupport.getAllTasks().stream().anyMatch(task -> task.getTaskId().equals(command.taskId()))) {
                throw exception;
            }
            log.info("Task {} of application {} was completed before", command.taskId(), command.applicationId());
        }
    }
}
