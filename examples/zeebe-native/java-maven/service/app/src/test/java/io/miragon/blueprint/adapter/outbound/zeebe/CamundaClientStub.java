package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.CamundaFuture;
import io.camunda.client.api.ProblemDetail;
import io.camunda.client.api.command.ProblemException;
import io.camunda.client.api.search.filter.UserTaskFilter;
import io.camunda.client.api.search.request.UserTaskSearchRequest;
import io.camunda.client.api.search.request.UserTaskVariableSearchRequest;
import io.camunda.client.api.search.response.SearchResponse;
import io.camunda.client.api.search.response.UserTask;
import io.camunda.client.api.search.response.Variable;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;
import org.mockito.ArgumentMatchers;

/** A mocked {@link CamundaClient} that answers the user task and variable searches of the Zeebe adapters. */
public class CamundaClientStub {

    public final CamundaClient client = mock(CamundaClient.class);

    public void openTasks(UserTask... tasks) {
        UserTaskSearchRequest request = mock(UserTaskSearchRequest.class);
        when(client.newUserTaskSearchRequest()).thenReturn(request);
        when(request.filter(ArgumentMatchers.<Consumer<UserTaskFilter>>any())).thenReturn(request);
        CamundaFuture<SearchResponse<UserTask>> future = completedFuture(searchResponse(List.of(tasks)));
        when(request.send()).thenReturn(future);
    }

    /** The task's scope carries the application id, JSON-quoted as Zeebe returns it. */
    public void taskVariables(long userTaskKey, String applicationId) {
        Variable variable = mock(Variable.class);
        when(variable.getName()).thenReturn("applicationId");
        when(variable.getValue()).thenReturn("\"" + applicationId + "\"");
        UserTaskVariableSearchRequest request = mock(UserTaskVariableSearchRequest.class);
        when(client.newUserTaskVariableSearchRequest(userTaskKey)).thenReturn(request);
        CamundaFuture<SearchResponse<Variable>> future = completedFuture(searchResponse(List.of(variable)));
        when(request.send()).thenReturn(future);
    }

    /** The engine answers the variable search with an HTTP error, a 404 for a task completed meanwhile. */
    @SuppressWarnings("unchecked")
    public void taskVariablesFail(long userTaskKey, int statusCode) {
        CamundaFuture<SearchResponse<Variable>> failedFuture = mock(CamundaFuture.class);
        when(failedFuture.join()).thenThrow(new ProblemException(statusCode, "engine error", new ProblemDetail()));
        UserTaskVariableSearchRequest request = mock(UserTaskVariableSearchRequest.class);
        when(client.newUserTaskVariableSearchRequest(userTaskKey)).thenReturn(request);
        when(request.send()).thenReturn(failedFuture);
    }

    public UserTask userTask(long userTaskKey) {
        return userTask(userTaskKey, OffsetDateTime.now());
    }

    public UserTask userTask(long userTaskKey, OffsetDateTime createdAt) {
        UserTask task = mock(UserTask.class);
        when(task.getUserTaskKey()).thenReturn(userTaskKey);
        when(task.getCreationDate()).thenReturn(createdAt);
        return task;
    }

    @SuppressWarnings("unchecked")
    public <T> CamundaFuture<T> completedFuture(T value) {
        CamundaFuture<T> future = mock(CamundaFuture.class);
        when(future.join()).thenReturn(value);
        return future;
    }

    @SuppressWarnings("unchecked")
    private static <T> SearchResponse<T> searchResponse(List<T> items) {
        SearchResponse<T> response = mock(SearchResponse.class);
        when(response.items()).thenReturn(items);
        return response;
    }
}
