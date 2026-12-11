package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.EmbeddedPullServiceTaskDelivery
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestCapabilities
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext
import org.cibseven.bpm.engine.ProcessEngine
import org.cibseven.bpm.engine.impl.util.ClockUtil
import java.time.Duration
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The library's context on an engine of its own, with the adapter's pull delivery running every 100 ms, so
 * the workers the test registers receive their tasks. Letting time pass only moves the clock: the job executor
 * runs the timers then due.
 */
internal class StandaloneEngineProcessTestContext(
    private val engineContext: ProcessTestContext,
    private val engine: ProcessEngine,
    private val delivery: EmbeddedPullServiceTaskDelivery,
) : ProcessTestContext by engineContext {

    private val deliveryScheduler = Executors.newSingleThreadScheduledExecutor().apply {
        scheduleWithFixedDelay({ runCatching { delivery.refresh() } }, 0, DELIVERY_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)
    }

    override fun capabilities(): ProcessTestCapabilities = MovingClock

    override fun close() {
        deliveryScheduler.shutdownNow()
        engine.close()
        ClockUtil.reset()
    }

    private object MovingClock : ProcessTestCapabilities {
        override fun supportsTimeTravel() = true

        override fun timePasses(duration: Duration) {
            ClockUtil.setCurrentTime(Date.from(ClockUtil.getCurrentTime().toInstant().plus(duration)))
        }
    }

    private companion object {
        const val DELIVERY_INTERVAL_MILLIS = 100L
    }
}
