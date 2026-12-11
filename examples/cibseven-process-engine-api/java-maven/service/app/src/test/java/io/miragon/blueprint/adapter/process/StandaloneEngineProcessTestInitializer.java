package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.correlation.CorrelationApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.correlation.SignalApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.deploy.DeploymentApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.process.CachingProcessDefinitionMetaDataResolver;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.process.StartProcessApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.shared.EngineCommandExecutor;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.CibSevenServiceTaskCompletionApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.CibSevenUserTaskCompletionApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.completion.LinearMemoryFailureRetrySupplier;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.EmbeddedPullServiceTaskDelivery;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.delivery.pull.NoOpPullServiceTaskDeliveryMetrics;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.modification.CibSevenUserTaskModificationApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.task.subscription.CibSevenTaskSubscriptionApiImpl;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.testing.CibSevenEmbeddedProcessTestContext;
import dev.bpmcrafters.processengineapi.adapter.cibseven.embedded.testing.CibSevenEmbeddedProcessTestRuntimeApis;
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext;
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializationRequest;
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializer;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.ProcessEngineConfiguration;
import org.cibseven.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.cibseven.bpm.engine.impl.jobexecutor.DefaultJobExecutor;
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessCoverageConfigurator;
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessEngineAdapter;

/**
 * Gives each scenario an engine of its own, without Spring: job executor on, full history and the Process Test
 * Coverage listeners, plus the adapter's pull delivery of external tasks and the runtime APIs the test registers
 * the workers with. The library's own initializer cannot be configured for this
 * (bpm-crafters/process-engine-api-testing#18, #19): it switches the job executor off and has no delivery.
 */
public class StandaloneEngineProcessTestInitializer implements ProcessTestInitializer {

    public static final String QUALIFIER = "cib-seven-standalone";

    private static final int MAX_TASKS = 100;
    private static final long LOCK_DURATION_IN_SECONDS = 1;
    private static final long RETRY_TIMEOUT_IN_SECONDS = 1;
    private static final int RETRIES = 3;
    private static final int DELIVERY_THREADS = 4;

    @Override
    public String qualifier() {
        return QUALIFIER;
    }

    @Override
    public ProcessTestContext initialize(ProcessTestInitializationRequest request) {
        ProcessEngine engine = buildEngine();
        new ProcessEngineAdapter(engine, ProcessTestCoverageExtension.collector(request.getTestClass())).initializeListeners();
        EngineCommandExecutor commandExecutor = new EngineCommandExecutor(Runnable::run);
        InMemSubscriptionRepository subscriptions = new InMemSubscriptionRepository();
        CachingProcessDefinitionMetaDataResolver metadata =
            new CachingProcessDefinitionMetaDataResolver(engine.getRepositoryService(), new HashMap<>(), new HashMap<>());
        String workerId = "process-test-" + request.getTestClass().getSimpleName();
        CibSevenEmbeddedProcessTestContext engineContext =
            new CibSevenEmbeddedProcessTestContext(
                engine,
                new CibSevenEmbeddedProcessTestRuntimeApis(
                    new StartProcessApiImpl(engine.getRuntimeService(), engine.getRepositoryService(), commandExecutor, metadata),
                    new CibSevenTaskSubscriptionApiImpl(subscriptions, List.of()),
                    new CibSevenUserTaskCompletionApiImpl(engine.getTaskService(), subscriptions, commandExecutor),
                    new CibSevenUserTaskModificationApiImpl(engine.getTaskService(), commandExecutor),
                    new CibSevenServiceTaskCompletionApiImpl(
                        workerId, engine.getExternalTaskService(), subscriptions, new LinearMemoryFailureRetrySupplier(3, 1), commandExecutor),
                    new CorrelationApiImpl(engine.getRuntimeService(), commandExecutor),
                    new SignalApiImpl(engine.getRuntimeService(), commandExecutor),
                    new DeploymentApiImpl(engine.getRepositoryService(), commandExecutor, false)),
                metadata,
                workerId);
        EmbeddedPullServiceTaskDelivery delivery =
            new EmbeddedPullServiceTaskDelivery(
                engine.getExternalTaskService(),
                workerId,
                subscriptions,
                MAX_TASKS,
                LOCK_DURATION_IN_SECONDS,
                RETRY_TIMEOUT_IN_SECONDS,
                RETRIES,
                new ThreadPoolExecutor(DELIVERY_THREADS, DELIVERY_THREADS, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>()),
                new NoOpPullServiceTaskDeliveryMetrics());
        return new StandaloneEngineProcessTestContext(engineContext, engine, delivery);
    }

    private static ProcessEngine buildEngine() {
        String engineName = "process-test-" + UUID.randomUUID();
        DefaultJobExecutor jobExecutor = new DefaultJobExecutor();
        jobExecutor.setWaitTimeInMillis(50);
        jobExecutor.setMaxWait(200);
        StandaloneInMemProcessEngineConfiguration configuration = new StandaloneInMemProcessEngineConfiguration();
        configuration.setProcessEngineName(engineName);
        configuration.setJdbcUrl("jdbc:h2:mem:" + engineName + ";DB_CLOSE_DELAY=1000");
        configuration.setHistory(ProcessEngineConfiguration.HISTORY_FULL);
        configuration.setDatabaseSchemaUpdate(ProcessEngineConfiguration.DB_SCHEMA_UPDATE_TRUE);
        configuration.setJobExecutorActivate(true);
        configuration.setJobExecutor(jobExecutor);
        ProcessCoverageConfigurator.initializeProcessCoverageExtensions(configuration);
        return configuration.buildProcessEngine();
    }
}
