package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.CamundaClient
import io.camunda.client.api.CamundaFuture
import io.camunda.client.api.ProblemDetail
import io.camunda.client.api.command.ProblemException
import io.camunda.client.api.search.filter.UserTaskFilter
import io.camunda.client.api.search.request.UserTaskSearchRequest
import io.camunda.client.api.search.request.UserTaskVariableSearchRequest
import io.camunda.client.api.search.response.SearchResponse
import io.camunda.client.api.search.response.UserTask
import io.camunda.client.api.search.response.Variable
import io.mockk.every
import io.mockk.mockk
import java.time.OffsetDateTime
import java.util.function.Consumer

/** A mocked [CamundaClient] that answers the user task and variable searches of the Zeebe adapters. */
class CamundaClientStub {

    val client = mockk<CamundaClient>()

    fun openTasks(vararg tasks: UserTask) {
        val request = mockk<UserTaskSearchRequest>()
        every { client.newUserTaskSearchRequest() } returns request
        every { request.filter(any<Consumer<UserTaskFilter>>()) } returns request
        every { request.send() } returns completedFuture(searchResponse(tasks.toList()))
    }

    /** The task's scope carries the application id, JSON-quoted as Zeebe returns it. */
    fun taskVariables(userTaskKey: Long, applicationId: String) {
        val variable = mockk<Variable> {
            every { name } returns "applicationId"
            every { value } returns "\"$applicationId\""
        }
        val request = mockk<UserTaskVariableSearchRequest>()
        every { client.newUserTaskVariableSearchRequest(userTaskKey) } returns request
        every { request.send() } returns completedFuture(searchResponse(listOf(variable)))
    }

    /** The engine answers the variable search with an HTTP error, a 404 for a task completed meanwhile. */
    fun taskVariablesFail(userTaskKey: Long, statusCode: Int) {
        val failedFuture = mockk<CamundaFuture<SearchResponse<Variable>>> {
            every { join() } throws ProblemException(statusCode, "engine error", ProblemDetail())
        }
        val request = mockk<UserTaskVariableSearchRequest>()
        every { client.newUserTaskVariableSearchRequest(userTaskKey) } returns request
        every { request.send() } returns failedFuture
    }

    fun userTask(userTaskKey: Long, createdAt: OffsetDateTime = OffsetDateTime.now()) = mockk<UserTask> {
        every { this@mockk.userTaskKey } returns userTaskKey
        every { creationDate } returns createdAt
    }

    fun <T> completedFuture(value: T) = mockk<CamundaFuture<T>> { every { join() } returns value }

    private fun <T> searchResponse(items: List<T>) = mockk<SearchResponse<T>> { every { items() } returns items }
}
