package io.miragon.blueprint.adapter.process

import org.cibseven.bpm.client.spring.annotation.ExternalTaskSubscription
import org.cibseven.bpm.client.task.ExternalTaskHandler
import org.cibseven.bpm.engine.ProcessEngine

/**
 * Runs this service's **real external-task workers** against the in-memory test engine, so a process
 * test drives the same code that handles the task in production: reading variables, calling the use
 * case, completing with output variables or raising a BPMN error. Only the transport is left out: the
 * external-task client would fetch the task over `/engine-rest`; here it comes straight from the engine's
 * Java API, so the test needs no HTTP server, no Spring context and no polling.
 *
 * Every service-task topic of the models must have exactly one worker, found through the worker's own
 * `@ExternalTaskSubscription`, so a new service task without a worker fails here.
 */
class ExternalTaskWorkers(private val engine: ProcessEngine, workers: List<ExternalTaskHandler>) {

    private val jobExecutor = TestJobExecutor(engine)

    private val workersByTopic: Map<String, ExternalTaskHandler> = workers.associateBy { it.subscribedTopic() }

    init {
        require(workersByTopic.size == workers.size) { "two workers subscribe to the same topic" }
        require(workersByTopic.keys == ServiceTasks.all.toSet()) {
            "every service-task topic needs exactly one worker: missing ${ServiceTasks.all - workersByTopic.keys}, " +
                "unknown ${workersByTopic.keys - ServiceTasks.all.toSet()}"
        }
    }

    /**
     * Lets the worker of [topicName] handle the **single** waiting task of that topic, as the external-task
     * client would after fetching it, then follows the process until it waits again. Fails if the task is
     * not (uniquely) waiting, or if the worker leaves it open, which means it reported a failure instead of
     * completing it or raising a BPMN error.
     */
    fun handle(topicName: String) {
        val tasks = engine.externalTaskService.fetchAndLock(2, TEST_WORKER)
            .topic(topicName, TEST_LOCK_DURATION_MS)
            .includeExtensionProperties()
            .execute()
        require(tasks.size == 1) { "expected exactly one waiting external task for topic '$topicName', found ${tasks.size}" }
        val task = tasks.single()

        workersByTopic.getValue(topicName).execute(EngineLockedTask(task), EngineTaskService(engine, TEST_WORKER))

        val leftOpen = engine.externalTaskService.createExternalTaskQuery().externalTaskId(task.id).singleResult()
        check(leftOpen == null) {
            "the worker for '$topicName' left its task open: ${leftOpen?.errorMessage ?: "neither completed nor a BPMN error"}"
        }
        jobExecutor.runUntilWaitState()
    }

    private fun ExternalTaskHandler.subscribedTopic(): String =
        requireNotNull(javaClass.getAnnotation(ExternalTaskSubscription::class.java)) {
            "${javaClass.simpleName} has no @ExternalTaskSubscription"
        }.topicName

    private companion object {
        /** Worker id the test engine locks external tasks with. */
        const val TEST_WORKER = "test-worker"

        /** Lock duration for tests; irrelevant because the worker handles the task right after locking it. */
        const val TEST_LOCK_DURATION_MS = 60_000L
    }
}
