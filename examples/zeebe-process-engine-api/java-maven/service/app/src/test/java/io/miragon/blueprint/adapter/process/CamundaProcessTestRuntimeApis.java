package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.MetaInfo;
import dev.bpmcrafters.processengineapi.MetaInfoAware;
import dev.bpmcrafters.processengineapi.adapter.c8.correlation.CorrelationApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.correlation.SignalApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.deploy.DeploymentApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.process.StartProcessApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.C8CamundaClientUserTaskCompletionApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.C8ExternalServiceTaskCompletionApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.LinearMemoryFailureRetrySupplier;
import dev.bpmcrafters.processengineapi.adapter.c8.task.modification.C8CamundaClientUserTaskModificationApiImpl;
import dev.bpmcrafters.processengineapi.adapter.c8.task.subscription.C8TaskSubscriptionApiImpl;
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi;
import dev.bpmcrafters.processengineapi.correlation.SignalApi;
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand;
import dev.bpmcrafters.processengineapi.deploy.DeploymentApi;
import dev.bpmcrafters.processengineapi.deploy.DeploymentInformation;
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository;
import dev.bpmcrafters.processengineapi.process.ProcessInformation;
import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd;
import dev.bpmcrafters.processengineapi.process.StartProcessCommand;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi;
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.UserTaskModificationApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestRuntimeApis;
import io.camunda.client.CamundaClient;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The adapter's APIs on the scenario's client, with two differences for process tests:
 * <ul>
 *   <li>a start by message correlates the message instead of publishing it, because only correlating tells the key
 *       of the instance it started (the adapter's publish answers with an empty instance id);</li>
 *   <li>a deployment waits a moment, until the engine has opened the message start events of the new models.</li>
 * </ul>
 */
public class CamundaProcessTestRuntimeApis implements ProcessTestRuntimeApis {

    private static final long PROPAGATION_DELAY_MILLIS = 1_000L;

    private final StartProcessApi start;
    private final TaskSubscriptionApi tasks;
    private final UserTaskCompletionApi userCompletion;
    private final UserTaskModificationApi userModification;
    private final ServiceTaskCompletionApi serviceCompletion;
    private final CorrelationApi correlation;
    private final SignalApi signal;
    private final DeploymentApi deployment;

    CamundaProcessTestRuntimeApis(CamundaClient client, InMemSubscriptionRepository subscriptions) {
        this.start = new MessageStartReturningInstance(client, new StartProcessApiImpl(client));
        this.tasks = new C8TaskSubscriptionApiImpl(subscriptions, null);
        this.userCompletion = new C8CamundaClientUserTaskCompletionApiImpl(client, subscriptions);
        this.userModification = new C8CamundaClientUserTaskModificationApiImpl(client);
        this.serviceCompletion =
            new C8ExternalServiceTaskCompletionApiImpl(client, subscriptions, new LinearMemoryFailureRetrySupplier(3, 1));
        this.correlation = new CorrelationApiImpl(client);
        this.signal = new SignalApiImpl(client);
        this.deployment = new PropagatedDeployment(new DeploymentApiImpl(client));
    }

    @Override
    public StartProcessApi startProcessApi() {
        return start;
    }

    @Override
    public TaskSubscriptionApi taskSubscriptionApi() {
        return tasks;
    }

    @Override
    public UserTaskCompletionApi userTaskCompletionApi() {
        return userCompletion;
    }

    @Override
    public UserTaskModificationApi userTaskModificationApi() {
        return userModification;
    }

    @Override
    public ServiceTaskCompletionApi serviceTaskCompletionApi() {
        return serviceCompletion;
    }

    @Override
    public CorrelationApi correlationApi() {
        return correlation;
    }

    @Override
    public SignalApi signalApi() {
        return signal;
    }

    @Override
    public DeploymentApi deploymentApi() {
        return deployment;
    }

    private record MessageStartReturningInstance(CamundaClient client, StartProcessApi delegate) implements StartProcessApi {

        @Override
        public CompletableFuture<ProcessInformation> startProcess(StartProcessCommand cmd) {
            if (cmd instanceof StartProcessByMessageCmd byMessage) {
                return client.newCorrelateMessageCommand()
                    .messageName(byMessage.getMessageName())
                    .withoutCorrelationKey()
                    .variables(byMessage.getPayloadSupplier().get())
                    .send()
                    .toCompletableFuture()
                    .thenApply(response -> new ProcessInformation(response.getProcessInstanceKey().toString(), Map.of()));
            }
            return delegate.startProcess(cmd);
        }

        @Override
        public MetaInfo meta(MetaInfoAware instance) {
            return delegate.meta(instance);
        }

        @Override
        public Set<String> getSupportedRestrictions() {
            return delegate.getSupportedRestrictions();
        }
    }

    private record PropagatedDeployment(DeploymentApi delegate) implements DeploymentApi {

        @Override
        public CompletableFuture<DeploymentInformation> deploy(DeployBundleCommand cmd) {
            return delegate.deploy(cmd).thenApply(deployment -> {
                try {
                    Thread.sleep(PROPAGATION_DELAY_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for the deployment", e);
                }
                return deployment;
            });
        }

        @Override
        public MetaInfo meta(MetaInfoAware instance) {
            return delegate.meta(instance);
        }
    }
}
