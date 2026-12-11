package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.correlation.CorrelationApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.correlation.SignalApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.deploy.DeploymentApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.process.CachingProcessDefinitionMetaDataResolver
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.process.StartProcessApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.shared.EngineCommandExecutor
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.CibSevenServiceTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.CibSevenUserTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.LinearMemoryFailureRetrySupplier
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.EmbeddedPullServiceTaskDelivery
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.NoOpPullServiceTaskDeliveryMetrics
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.modification.CibSevenUserTaskModificationApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.subscription.CibSevenTaskSubscriptionApiImpl
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.testing.CibSevenEmbeddedProcessTestContext
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.testing.CibSevenEmbeddedProcessTestRuntimeApis
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializationRequest
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializer
import org.cibseven.bpm.engine.ProcessEngine
import org.cibseven.bpm.engine.ProcessEngineConfiguration
import org.cibseven.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration
import org.cibseven.bpm.engine.impl.jobexecutor.DefaultJobExecutor
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessCoverageConfigurator
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessEngineAdapter
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Gives each scenario an engine of its own, without Spring: job executor on, full history and the Process Test
 * Coverage listeners, plus the adapter's pull delivery of external tasks and the runtime APIs the test registers
 * the workers with. The library's own initializer cannot be configured for this
 * (bpm-crafters/process-engine-api-testing#18, #19): it switches the job executor off and has no delivery.
 */
class StandaloneEngineProcessTestInitializer : ProcessTestInitializer {

    override fun qualifier() = QUALIFIER

    override fun initialize(request: ProcessTestInitializationRequest): ProcessTestContext {
        val engine = buildEngine()
        ProcessEngineAdapter(engine, ProcessTestCoverageExtension.collector(request.testClass)).initializeListeners()
        val commandExecutor = EngineCommandExecutor { it.run() }
        val subscriptions = InMemSubscriptionRepository()
        val metadata = CachingProcessDefinitionMetaDataResolver(engine.repositoryService)
        val workerId = "process-test-${request.testClass.simpleName}"
        val engineContext =
            CibSevenEmbeddedProcessTestContext(
                processEngine = engine,
                runtimeApis = CibSevenEmbeddedProcessTestRuntimeApis(
                    startProcessApi = StartProcessApiImpl(engine.runtimeService, engine.repositoryService, commandExecutor, metadata),
                    taskSubscriptionApi = CibSevenTaskSubscriptionApiImpl(subscriptions),
                    userTaskCompletionApi = CibSevenUserTaskCompletionApiImpl(engine.taskService, subscriptions, commandExecutor),
                    userTaskModificationApi = CibSevenUserTaskModificationApiImpl(engine.taskService, commandExecutor),
                    serviceTaskCompletionApi = CibSevenServiceTaskCompletionApiImpl(
                        workerId, engine.externalTaskService, subscriptions, LinearMemoryFailureRetrySupplier(3, 1), commandExecutor,
                    ),
                    correlationApi = CorrelationApiImpl(engine.runtimeService, commandExecutor),
                    signalApi = SignalApiImpl(engine.runtimeService, commandExecutor),
                    deploymentApi = DeploymentApiImpl(engine.repositoryService, commandExecutor),
                ),
                metadata = metadata,
                workerId = workerId,
            )
        val delivery =
            EmbeddedPullServiceTaskDelivery(
                externalTaskService = engine.externalTaskService,
                workerId = workerId,
                subscriptionRepository = subscriptions,
                maxTasks = 100,
                lockDurationInSeconds = 1,
                retryTimeoutInSeconds = 1,
                retries = 3,
                executorService = ThreadPoolExecutor(4, 4, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue()),
                metrics = NoOpPullServiceTaskDeliveryMetrics(),
            )
        return StandaloneEngineProcessTestContext(engineContext, engine, delivery)
    }

    private fun buildEngine(): ProcessEngine =
        object : StandaloneInMemProcessEngineConfiguration() {
            init {
                processEngineName = "process-test-${UUID.randomUUID()}"
                jdbcUrl = "jdbc:h2:mem:$processEngineName;DB_CLOSE_DELAY=1000"
                history = ProcessEngineConfiguration.HISTORY_FULL
                databaseSchemaUpdate = ProcessEngineConfiguration.DB_SCHEMA_UPDATE_TRUE
                jobExecutorActivate = true
                jobExecutor = DefaultJobExecutor().apply {
                    waitTimeInMillis = 50
                    maxWait = 200
                }
                ProcessCoverageConfigurator.initializeProcessCoverageExtensions(this)
            }
        }.buildProcessEngine()

    companion object {
        const val QUALIFIER = "cib-seven-standalone"
    }
}
