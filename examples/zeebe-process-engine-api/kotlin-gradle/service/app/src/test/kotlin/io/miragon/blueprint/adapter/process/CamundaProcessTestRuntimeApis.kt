package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.adapter.c8.correlation.CorrelationApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.correlation.SignalApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.deploy.DeploymentApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.process.StartProcessApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.C8CamundaClientUserTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.C8ExternalServiceTaskCompletionApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.task.completion.LinearMemoryFailureRetrySupplier
import dev.bpmcrafters.processengineapi.adapter.c8.task.modification.C8CamundaClientUserTaskModificationApiImpl
import dev.bpmcrafters.processengineapi.adapter.c8.task.subscription.C8TaskSubscriptionApiImpl
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand
import dev.bpmcrafters.processengineapi.deploy.DeploymentApi
import dev.bpmcrafters.processengineapi.deploy.DeploymentInformation
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository
import dev.bpmcrafters.processengineapi.process.ProcessInformation
import dev.bpmcrafters.processengineapi.process.StartProcessApi
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd
import dev.bpmcrafters.processengineapi.process.StartProcessCommand
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestRuntimeApis
import io.camunda.client.CamundaClient
import java.util.concurrent.CompletableFuture

/**
 * The adapter's APIs on the scenario's client, with two differences for process tests:
 * - a start by message correlates the message instead of publishing it, because only correlating tells the
 *   key of the instance it started (the adapter's publish answers with an empty instance id);
 * - a deployment waits a moment, until the engine has opened the message start events of the new models.
 */
class CamundaProcessTestRuntimeApis(
    client: CamundaClient,
    subscriptions: InMemSubscriptionRepository,
) : ProcessTestRuntimeApis {

    private val start = MessageStartReturningInstance(client, StartProcessApiImpl(client))
    private val tasks = C8TaskSubscriptionApiImpl(subscriptions, null)
    private val userCompletion = C8CamundaClientUserTaskCompletionApiImpl(client, subscriptions)
    private val userModification = C8CamundaClientUserTaskModificationApiImpl(client)
    private val serviceCompletion = C8ExternalServiceTaskCompletionApiImpl(client, subscriptions, LinearMemoryFailureRetrySupplier(3, 1))
    private val correlation = CorrelationApiImpl(client)
    private val signal = SignalApiImpl(client)
    private val deployment = PropagatedDeployment(DeploymentApiImpl(client))

    override fun startProcessApi(): StartProcessApi = start

    override fun taskSubscriptionApi() = tasks

    override fun userTaskCompletionApi() = userCompletion

    override fun userTaskModificationApi() = userModification

    override fun serviceTaskCompletionApi() = serviceCompletion

    override fun correlationApi() = correlation

    override fun signalApi() = signal

    override fun deploymentApi(): DeploymentApi = deployment

    private class MessageStartReturningInstance(
        private val client: CamundaClient,
        private val delegate: StartProcessApi,
    ) : StartProcessApi by delegate {
        override fun startProcess(cmd: StartProcessCommand): CompletableFuture<ProcessInformation> =
            if (cmd is StartProcessByMessageCmd) {
                client.newCorrelateMessageCommand()
                    .messageName(cmd.messageName)
                    .withoutCorrelationKey()
                    .variables(cmd.payloadSupplier.get())
                    .send()
                    .toCompletableFuture()
                    .thenApply { ProcessInformation(it.processInstanceKey.toString(), emptyMap()) }
            } else {
                delegate.startProcess(cmd)
            }
    }

    private class PropagatedDeployment(private val delegate: DeploymentApi) : DeploymentApi by delegate {
        override fun deploy(cmd: DeployBundleCommand): CompletableFuture<DeploymentInformation> =
            delegate.deploy(cmd).thenApply { deployment -> deployment.also { Thread.sleep(PROPAGATION_DELAY_MILLIS) } }
    }

    private companion object {
        const val PROPAGATION_DELAY_MILLIS = 1_000L
    }
}
