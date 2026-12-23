package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes.StartEventLeasingRequestReceived;
import io.miragon.bpmn.runtime.FlowNode;
import io.miragon.bpmn.runtime.MessageName;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.runtime.Job;
import org.cibseven.bpm.engine.runtime.ProcessInstance;
import org.cibseven.bpm.engine.task.Task;

import java.util.Map;

/**
 * Drives the bike-leasing process in the test engine from outside, the way the customer, the dealer,
 * the clerk and the clock do in production: it starts a case, correlates messages, completes user tasks
 * and fires timers. After each action it follows the process through its async continuations until it
 * waits again, as the job executor does in production. The service tasks are not driven here: the real
 * workers handle them through {@link ExternalTaskWorkers}.
 */
class BikeLeasingProcessDriver {

    private final ProcessEngine engine;

    private final TestJobExecutor jobExecutor;

    BikeLeasingProcessDriver(ProcessEngine engine) {
        this.engine = engine;
        this.jobExecutor = new TestJobExecutor(engine);
    }

    /** Starts the process through its message start event, keyed by {@code businessKey}. */
    void startLeasing(String businessKey, int age, double income, String bikeId) {
        engine.getRuntimeService().startProcessInstanceByMessage(
                Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(),
                businessKey,
                Map.of(
                        StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue(), businessKey,
                        StartEventLeasingRequestReceived.Variables.BIKE_ID.getValue(), bikeId,
                        StartEventLeasingRequestReceived.Variables.MONTHLY_NET_INCOME.getValue(), income,
                        StartEventLeasingRequestReceived.Variables.AGE.getValue(), age));
        jobExecutor.runUntilWaitState();
    }

    /** Finds the bike-leasing process instance for the given business key. Fails the test if none exists. */
    ProcessInstance findInstance(String businessKey) {
        ProcessInstance instance = engine.getRuntimeService()
                .createProcessInstanceQuery()
                .processDefinitionKey(BikeLeasingProcessProcessApi.PROCESS_ID.getValue())
                .processInstanceBusinessKey(businessKey)
                .singleResult();
        assertThat(instance).as("process instance for business key %s", businessKey).isNotNull();
        return instance;
    }

    /** Correlates {@code message} to the instance identified by {@code businessKey}. */
    void correlateMessage(MessageName message, String businessKey) {
        engine.getRuntimeService()
                .createMessageCorrelation(message.getValue())
                .processInstanceBusinessKey(businessKey)
                .correlate();
        jobExecutor.runUntilWaitState();
    }

    void completeUserTask(String taskDefinitionKey) {
        completeUserTask(taskDefinitionKey, Map.of());
    }

    /** Completes the single waiting user task with {@code taskDefinitionKey}. */
    void completeUserTask(String taskDefinitionKey, Map<String, Object> variables) {
        Task task = engine.getTaskService().createTaskQuery().taskDefinitionKey(taskDefinitionKey).singleResult();
        if (task == null) {
            throw new IllegalArgumentException("no waiting user task '" + taskDefinitionKey + "'");
        }
        engine.getTaskService().complete(task.getId(), variables);
        jobExecutor.runUntilWaitState();
    }

    /**
     * Fires the timer job of the given boundary/catch event directly, regardless of its due date — the
     * tests verify the timer path is wired correctly, not the real-world waiting duration.
     */
    void fireTimer(FlowNode timerEvent) {
        Job timer = engine.getManagementService()
                .createJobQuery()
                .timers()
                .activityId(timerEvent.getId().getValue())
                .singleResult();
        if (timer == null) {
            throw new IllegalArgumentException(
                    "no timer job found for activity '" + timerEvent.getId().getValue() + "'");
        }
        engine.getManagementService().executeJob(timer.getId());
        jobExecutor.runUntilWaitState();
    }
}
