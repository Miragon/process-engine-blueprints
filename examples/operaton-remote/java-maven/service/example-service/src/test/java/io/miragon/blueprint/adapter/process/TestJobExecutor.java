package io.miragon.blueprint.adapter.process;

import org.operaton.bpm.engine.ProcessEngine;
import org.operaton.bpm.engine.runtime.Job;

import java.util.List;

/**
 * Plays the engine's job executor in the test: it runs the async continuations an action left behind,
 * one after the other, until the process waits again for something from outside (an external task, a
 * user task, a message or a timer). The test engine keeps its own job executor off, so the continuations
 * run in the test thread, and a failing one fails the test with its exception instead of being retried.
 * Timers are left alone: a test fires them on purpose through {@link BikeLeasingProcessDriver#fireTimer}.
 */
class TestJobExecutor {

    /** Guards against a model that loops through async continuations forever. */
    private static final int MAX_CONTINUATIONS = 100;

    private final ProcessEngine engine;

    TestJobExecutor(ProcessEngine engine) {
        this.engine = engine;
    }

    /** Runs every due async continuation, including the ones each of them creates, until none is left. */
    void runUntilWaitState() {
        for (int executed = 0; executed < MAX_CONTINUATIONS; executed++) {
            List<Job> continuations =
                    engine.getManagementService().createJobQuery().messages().executable().listPage(0, 1);
            if (continuations.isEmpty()) {
                return;
            }
            engine.getManagementService().executeJob(continuations.get(0).getId());
        }
        throw new IllegalStateException("more than " + MAX_CONTINUATIONS
                + " async continuations in a row: does the model loop without a wait state?");
    }
}
