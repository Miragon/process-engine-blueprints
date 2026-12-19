package io.miragon.blueprint.adapter.process

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.bpmn.runtime.FlowNode
import io.miragon.bpmn.runtime.MessageName
import org.assertj.core.api.Assertions.assertThat
import org.operaton.bpm.engine.ProcessEngine
import org.operaton.bpm.engine.runtime.ProcessInstance

/**
 * Drives the bike-leasing process in the test engine from outside, the way the customer, the dealer,
 * the clerk and the clock do in production: it starts a case, correlates messages, completes user tasks
 * and fires timers. After each action it follows the process through its async continuations until it
 * waits again, as the job executor does in production. The service tasks are not driven here: the real
 * workers handle them through [ExternalTaskWorkers].
 */
class BikeLeasingProcessDriver(private val engine: ProcessEngine) {

    private val jobExecutor = TestJobExecutor(engine)

    /** Starts the process through its message start event, keyed by [businessKey]. */
    fun startLeasing(businessKey: String, age: Int, income: Double, bikeId: String) {
        val start = FlowNodes.StartEventLeasingRequestReceived.Variables
        engine.runtimeService.startProcessInstanceByMessage(
            Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.value,
            businessKey,
            mapOf(
                start.APPLICATION_ID.value to businessKey,
                start.BIKE_ID.value to bikeId,
                start.MONTHLY_NET_INCOME.value to income,
                start.AGE.value to age,
            ),
        )
        jobExecutor.runUntilWaitState()
    }

    /** Finds the bike-leasing process instance for the given business key. Fails the test if none exists. */
    fun findInstance(businessKey: String): ProcessInstance {
        val instance = engine.runtimeService.createProcessInstanceQuery()
            .processDefinitionKey(BikeLeasingProcessProcessApi.PROCESS_ID.value)
            .processInstanceBusinessKey(businessKey)
            .singleResult()
        assertThat(instance).`as`("process instance for business key %s", businessKey).isNotNull
        return instance!!
    }

    /** Correlates [message] to the instance identified by [businessKey]. */
    fun correlateMessage(message: MessageName, businessKey: String) {
        engine.runtimeService.createMessageCorrelation(message.value).processInstanceBusinessKey(businessKey).correlate()
        jobExecutor.runUntilWaitState()
    }

    /** Completes the single waiting user task with [taskDefinitionKey]. */
    fun completeUserTask(taskDefinitionKey: String, variables: Map<String, Any> = emptyMap()) {
        val task = engine.taskService.createTaskQuery().taskDefinitionKey(taskDefinitionKey).singleResult()
        requireNotNull(task) { "no waiting user task '$taskDefinitionKey'" }
        engine.taskService.complete(task.id, variables)
        jobExecutor.runUntilWaitState()
    }

    /**
     * Fires the timer job of the given boundary/catch event directly, regardless of its due date — the
     * tests verify the timer path is wired correctly, not the real-world waiting duration.
     */
    fun fireTimer(timerEvent: FlowNode) {
        val timer = engine.managementService.createJobQuery().timers().activityId(timerEvent.id.value).singleResult()
        requireNotNull(timer) { "no timer job found for activity '${timerEvent.id.value}'" }
        engine.managementService.executeJob(timer.id)
        jobExecutor.runUntilWaitState()
    }
}
