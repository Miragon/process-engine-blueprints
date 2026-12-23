package io.miragon.blueprint.adapter.process

import org.cibseven.bpm.engine.ProcessEngine

/**
 * Plays the engine's job executor in the test: it runs the async continuations an action left behind,
 * one after the other, until the process waits again for something from outside (an external task, a
 * user task, a message or a timer). The test engine keeps its own job executor off, so the continuations
 * run in the test thread, and a failing one fails the test with its exception instead of being retried.
 * Timers are left alone: a test fires them on purpose through [BikeLeasingProcessDriver.fireTimer].
 */
class TestJobExecutor(private val engine: ProcessEngine) {

    /** Runs every due async continuation, including the ones each of them creates, until none is left. */
    fun runUntilWaitState() {
        repeat(MAX_CONTINUATIONS) {
            val continuation = engine.managementService.createJobQuery().messages().executable().listPage(0, 1).firstOrNull()
                ?: return
            engine.managementService.executeJob(continuation.id)
        }
        error("more than $MAX_CONTINUATIONS async continuations in a row: does the model loop without a wait state?")
    }

    private companion object {
        /** Guards against a model that loops through async continuations forever. */
        const val MAX_CONTINUATIONS = 100
    }
}
