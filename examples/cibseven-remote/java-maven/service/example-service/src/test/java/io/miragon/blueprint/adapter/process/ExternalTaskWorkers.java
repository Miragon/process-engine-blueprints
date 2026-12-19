package io.miragon.blueprint.adapter.process;

import org.cibseven.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.cibseven.bpm.client.task.ExternalTaskHandler;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.externaltask.ExternalTask;
import org.cibseven.bpm.engine.externaltask.LockedExternalTask;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Runs this service's <b>real external-task workers</b> against the in-memory test engine, so a process
 * test drives the same code that handles the task in production: reading variables, calling the use
 * case, completing with output variables or raising a BPMN error. Only the transport is left out: the
 * external-task client would fetch the task over {@code /engine-rest}; here it comes straight from the
 * engine's Java API, so the test needs no HTTP server, no Spring context and no polling.
 *
 * <p>Every service-task topic of the models must have exactly one worker, found through the worker's own
 * {@code @ExternalTaskSubscription}, so a new service task without a worker fails here.
 */
class ExternalTaskWorkers {

    /** Worker id the test engine locks external tasks with. */
    private static final String TEST_WORKER = "test-worker";

    /** Lock duration for tests; irrelevant because the worker handles the task right after locking it. */
    private static final long TEST_LOCK_DURATION_MS = 60_000L;

    private final ProcessEngine engine;

    private final TestJobExecutor jobExecutor;

    private final Map<String, ExternalTaskHandler> workersByTopic;

    ExternalTaskWorkers(ProcessEngine engine, List<ExternalTaskHandler> workers) {
        this.engine = engine;
        this.jobExecutor = new TestJobExecutor(engine);
        this.workersByTopic = workers.stream()
                .collect(Collectors.toMap(ExternalTaskWorkers::subscribedTopic, Function.identity(), (first, second) -> {
                    throw new IllegalArgumentException("two workers subscribe to the same topic");
                }));
        Set<String> missing = new HashSet<>(ServiceTasks.all());
        missing.removeAll(workersByTopic.keySet());
        Set<String> unknown = new HashSet<>(workersByTopic.keySet());
        unknown.removeAll(ServiceTasks.all());
        if (!missing.isEmpty() || !unknown.isEmpty()) {
            throw new IllegalArgumentException(
                    "every service-task topic needs exactly one worker: missing " + missing + ", unknown " + unknown);
        }
    }

    /**
     * Lets the worker of {@code topicName} handle the <b>single</b> waiting task of that topic, as the
     * external-task client would after fetching it, then follows the process until it waits again. Fails if
     * the task is not (uniquely) waiting, or if the worker leaves it open, which means it reported a failure
     * instead of completing it or raising a BPMN error.
     */
    void handle(String topicName) {
        List<LockedExternalTask> tasks = engine.getExternalTaskService()
                .fetchAndLock(2, TEST_WORKER)
                .topic(topicName, TEST_LOCK_DURATION_MS)
                .includeExtensionProperties()
                .execute();
        if (tasks.size() != 1) {
            throw new IllegalArgumentException(
                    "expected exactly one waiting external task for topic '" + topicName + "', found " + tasks.size());
        }
        LockedExternalTask task = tasks.get(0);

        workersByTopic.get(topicName).execute(new EngineLockedTask(task), new EngineTaskService(engine, TEST_WORKER));

        ExternalTask leftOpen =
                engine.getExternalTaskService().createExternalTaskQuery().externalTaskId(task.getId()).singleResult();
        if (leftOpen != null) {
            String reason = leftOpen.getErrorMessage() != null
                    ? leftOpen.getErrorMessage()
                    : "neither completed nor a BPMN error";
            throw new IllegalStateException("the worker for '" + topicName + "' left its task open: " + reason);
        }
        jobExecutor.runUntilWaitState();
    }

    private static String subscribedTopic(ExternalTaskHandler worker) {
        ExternalTaskSubscription subscription = worker.getClass().getAnnotation(ExternalTaskSubscription.class);
        if (subscription == null) {
            throw new IllegalArgumentException(worker.getClass().getSimpleName() + " has no @ExternalTaskSubscription");
        }
        return subscription.topicName();
    }
}
