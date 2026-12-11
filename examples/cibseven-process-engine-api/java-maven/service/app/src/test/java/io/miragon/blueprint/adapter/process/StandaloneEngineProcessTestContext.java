package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.EmbeddedPullServiceTaskDelivery;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestAssertApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestCapabilities;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestDiagnostics;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestPayloadApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestQueryApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestRuntimeApis;
import java.time.Duration;
import java.util.Date;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.impl.util.ClockUtil;

/**
 * The library's context on an engine of its own, with the adapter's pull delivery running every 100 ms, so the
 * workers the test registers receive their tasks. Letting time pass only moves the clock: the job executor runs
 * the timers then due.
 */
final class StandaloneEngineProcessTestContext implements ProcessTestContext {

    private static final long DELIVERY_INTERVAL_MILLIS = 100L;

    private static final ProcessTestCapabilities MOVING_CLOCK = new ProcessTestCapabilities() {
        @Override
        public boolean supportsTimeTravel() {
            return true;
        }

        @Override
        public void timePasses(Duration duration) {
            ClockUtil.setCurrentTime(Date.from(ClockUtil.getCurrentTime().toInstant().plus(duration)));
        }
    };

    private final ProcessTestContext engineContext;
    private final ProcessEngine engine;
    private final ScheduledExecutorService deliveryScheduler = Executors.newSingleThreadScheduledExecutor();

    StandaloneEngineProcessTestContext(
        ProcessTestContext engineContext, ProcessEngine engine, EmbeddedPullServiceTaskDelivery delivery) {
        this.engineContext = engineContext;
        this.engine = engine;
        deliveryScheduler.scheduleWithFixedDelay(
            () -> refreshQuietly(delivery), 0, DELIVERY_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
    }

    @Override
    public String qualifier() {
        return engineContext.qualifier();
    }

    @Override
    public ProcessTestRuntimeApis runtime() {
        return engineContext.runtime();
    }

    @Override
    public ProcessTestQueryApi query() {
        return engineContext.query();
    }

    @Override
    public ProcessTestAssertApi assertions() {
        return engineContext.assertions();
    }

    @Override
    public ProcessTestPayloadApi payloads() {
        return engineContext.payloads();
    }

    @Override
    public ProcessTestCapabilities capabilities() {
        return MOVING_CLOCK;
    }

    @Override
    public ProcessTestDiagnostics diagnostics() {
        return engineContext.diagnostics();
    }

    @Override
    public void close() {
        deliveryScheduler.shutdownNow();
        engine.close();
        ClockUtil.reset();
    }

    /** A failed delivery round must not end the schedule: the next round delivers the task again. */
    private static void refreshQuietly(EmbeddedPullServiceTaskDelivery delivery) {
        try {
            delivery.refresh();
        } catch (RuntimeException ignored) {
            // the next round retries
        }
    }
}
