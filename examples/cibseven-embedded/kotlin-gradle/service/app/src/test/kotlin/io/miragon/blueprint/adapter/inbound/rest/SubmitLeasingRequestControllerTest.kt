package io.miragon.blueprint.adapter.inbound.rest

import com.fasterxml.jackson.databind.ObjectMapper
import com.ninjasquad.springmockk.MockkBean
import io.miragon.blueprint.application.port.inbound.SubmitLeasingRequestUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.util.UUID

@WebMvcTest(SubmitLeasingRequestController::class)
class SubmitLeasingRequestControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var useCase: SubmitLeasingRequestUseCase

    private val mapper = ObjectMapper()

    @Test
    fun `user submits a leasing request`() {

        // given: valid input data & rest-operation
        val input = validInput()
        val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        val expectedCommand =
            SubmitLeasingRequestUseCase.Command(
                customerName = CustomerName("John Doe"),
                email = Email("john.doe@test.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-900"),
                bikeModel = "Gravel Explorer 900",
            )
        every { useCase.submit(any()) } returns applicationId
        val operation =
            post("/api/bike-leasing")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(input))

        // when: the request is performed
        val response = mockMvc.perform(operation).andReturn()

        // then: the use case is invoked with the mapped command and the id is returned
        assertThat(response.response.status).isEqualTo(200)
        assertThat(response.response.contentAsString).contains(applicationId.value.toString())
        verify { useCase.submit(expectedCommand) }
        confirmVerified(useCase)
    }

    @ParameterizedTest
    @ValueSource(strings = ["customerName", "email", "age", "monthlyNetIncome", "bikeId", "bikeModel"])
    fun `a request without a required field is rejected`(missingField: String) {

        // given: an otherwise valid request that lacks one required field
        val input = validInput() - missingField
        val operation =
            post("/api/bike-leasing")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(input))

        // when: the request is performed
        val response = mockMvc.perform(operation).andReturn()

        // then: it is an unreadable request and never reaches the use case
        assertThat(response.response.status).isEqualTo(400)
        assertThat(response.response.contentType).contains("application/problem+json")
        assertThat(response.response.contentAsString).contains("Failed to read request")
        confirmVerified(useCase)
    }

    @ParameterizedTest
    @ValueSource(strings = ["customerName", "email", "bikeId", "bikeModel"])
    fun `a request with a required text field set to null is rejected as unreadable`(nullField: String) {

        // given: an otherwise valid request that carries null for one required field
        val input = validInput() + (nullField to null)
        val operation =
            post("/api/bike-leasing")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(input))

        // when: the request is performed
        val response = mockMvc.perform(operation).andReturn()

        // then: it is an unreadable request and never reaches the use case
        assertThat(response.response.status).isEqualTo(400)
        assertThat(response.response.contentType).contains("application/problem+json")
        assertThat(response.response.contentAsString).contains("Failed to read request")
        confirmVerified(useCase)
    }

    private fun validInput(): Map<String, Any> =
        mapOf(
            "customerName" to "John Doe",
            "email" to "john.doe@test.com",
            "age" to 35,
            "monthlyNetIncome" to 3500.0,
            "bikeId" to "BIKE-900",
            "bikeModel" to "Gravel Explorer 900",
        )

    @Test
    fun `a fractional age is rejected instead of truncated`() {

        // given: an otherwise valid request whose age is not a whole number
        val input = validInput() + ("age" to 35.5)
        val operation =
            post("/api/bike-leasing")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(input))

        // when: the request is performed
        val response = mockMvc.perform(operation).andReturn()

        // then: it is an unreadable request and never reaches the use case
        assertThat(response.response.status).isEqualTo(400)
        assertThat(response.response.contentType).contains("application/problem+json")
        confirmVerified(useCase)
    }
}
