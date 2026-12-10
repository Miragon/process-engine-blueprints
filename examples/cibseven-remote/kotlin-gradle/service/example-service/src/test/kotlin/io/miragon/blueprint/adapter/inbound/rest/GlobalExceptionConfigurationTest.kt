package io.miragon.blueprint.adapter.inbound.rest

import com.ninjasquad.springmockk.MockkBean
import io.miragon.blueprint.application.port.inbound.ReportHandoverUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.web.client.HttpClientErrorException

@WebMvcTest(ReportHandoverController::class)
class GlobalExceptionConfigurationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var useCase: ReportHandoverUseCase

    @Test
    fun `a 4xx from the remote engine maps to 409 with problem+json`() {

        // given: the engine rejects the correlation because the token is no longer at that wait state.
        // Over REST the generated client surfaces this as a 4xx (HttpClientErrorException).
        val pathVar = "123e4567-e89b-12d3-a456-426614174000"
        every { useCase.reportHandover(any()) } throws
            HttpClientErrorException(HttpStatus.BAD_REQUEST, "No matching token")

        // when: the POST is performed
        val response =
            mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/report-handover", pathVar))
                .andReturn()

        // then: 409 Conflict is returned as application/problem+json
        assertThat(response.response.status).isEqualTo(409)
        assertThat(response.response.contentType).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE)
    }

    @Test
    fun `a status that does not allow the action maps to 409 with problem+json`() {
        // given: the application's status does not lead to the requested one
        val pathVar = "123e4567-e89b-12d3-a456-426614174000"
        every { useCase.reportHandover(any()) } throws
            TransitionNotAllowedException(ApplicationId.of(pathVar), LeasingStatus.RECEIVED, LeasingStatus.HANDED_OVER)
        // when: the POST is performed
        val response =
            mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/report-handover", pathVar))
                .andReturn()
        // then: 409 Conflict is returned as application/problem+json with type, title and detail
        assertThat(response.response.status).isEqualTo(409)
        assertThat(response.response.contentType).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE)
        assertThat(response.response.contentAsString)
            .contains(
                "\"type\":\"https://miravelo.example/problems/409\"",
                "\"title\":\"Action not available in the current state\"",
                "\"detail\":\"Application $pathVar cannot move from RECEIVED to HANDED_OVER\"",
            )
    }

    @Test
    fun `an unknown application maps to 404 with problem+json`() {

        // given: the service cannot find the application
        val pathVar = "123e4567-e89b-12d3-a456-426614174000"
        every { useCase.reportHandover(any()) } throws ApplicationNotFoundException(ApplicationId.of(pathVar))

        // when: the POST is performed
        val response =
            mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/report-handover", pathVar))
                .andReturn()

        // then: 404 Not Found is returned as application/problem+json with type, title and detail
        assertThat(response.response.status).isEqualTo(404)
        assertThat(response.response.contentType).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE)
        assertThat(response.response.contentAsString)
            .contains(
                "\"type\":\"https://miravelo.example/problems/404\"",
                "\"title\":\"Resource not found\"",
                "\"detail\":\"Unknown application $pathVar\"",
            )
    }

    @Test
    fun `invalid input maps to 400 with problem+json`() {

        // given: a path variable that is not a UUID

        // when: the POST is performed
        val response =
            mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/report-handover", "not-a-uuid"))
                .andReturn()

        // then: 400 Bad Request is returned as application/problem+json and the use case is never reached
        assertThat(response.response.status).isEqualTo(400)
        assertThat(response.response.contentType).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE)
        assertThat(response.response.contentAsString)
            .contains(
                "\"type\":\"https://miravelo.example/problems/400\"",
                "\"title\":\"Invalid request\"",
            )
        verify(exactly = 0) { useCase.reportHandover(any()) }
    }
}
