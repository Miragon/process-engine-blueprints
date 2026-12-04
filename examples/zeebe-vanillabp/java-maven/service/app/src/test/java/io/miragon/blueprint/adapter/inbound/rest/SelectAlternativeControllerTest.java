package io.miragon.blueprint.adapter.inbound.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(SelectAlternativeController.class)
class SelectAlternativeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SelectAlternativeUseCase useCase;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("client clarifies an alternative bike")
    void clientClarifiesAnAlternativeBike() throws Exception {

        // given: a decision body and the application-id path variable
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        Map<String, Object> body =
                Map.of("alternativeFound", true, "bikeId", "BIKE-ALT", "bikeModel", "Aero Road 700");

        // when: the request is performed
        MvcResult response = mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/clarify-alternative", pathVar)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andReturn();

        // then: the use case is invoked with the mapped command and the response is 202 Accepted
        assertThat(response.getResponse().getStatus()).isEqualTo(202);
        verify(useCase).selectAlternative(
                new SelectAlternativeUseCase.Command(
                        ApplicationId.of(pathVar), true, new BikeId("BIKE-ALT"), "Aero Road 700"));
        verifyNoMoreInteractions(useCase);
    }

    @Test
    @DisplayName("client reports that no alternative was found")
    void clientReportsThatNoAlternativeWasFound() throws Exception {

        // given: a decision body with no alternative and no bike details
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        Map<String, Object> body = Map.of("alternativeFound", false);

        // when: the request is performed
        MvcResult response = mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/clarify-alternative", pathVar)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andReturn();

        // then: the use case is invoked with a command carrying no alternative bike and the response is 202
        assertThat(response.getResponse().getStatus()).isEqualTo(202);
        verify(useCase).selectAlternative(
                new SelectAlternativeUseCase.Command(ApplicationId.of(pathVar), false, null, null));
        verifyNoMoreInteractions(useCase);
    }

    @Test
    @DisplayName("a decision without the alternative-found flag is rejected")
    void aDecisionWithoutTheAlternativeFoundFlagIsRejected() throws Exception {

        // given: a decision body that names a bike but not whether an alternative was found
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        Map<String, Object> body = Map.of("bikeId", "BIKE-ALT", "bikeModel", "Aero Road 700");

        // when: the request is performed
        MvcResult response = mockMvc
                .perform(post("/api/bike-leasing/{applicationId}/clarify-alternative", pathVar)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andReturn();

        // then: it is an unreadable request and never reaches the use case
        assertThat(response.getResponse().getStatus()).isEqualTo(400);
        assertThat(response.getResponse().getContentAsString()).contains("Failed to read request");
        verifyNoInteractions(useCase);
    }

    @Test
    void aNumberAsTheAlternativeFoundFlagIsRejectedInsteadOfReadAsABoolean() throws Exception {

        // given: a decision whose alternative-found flag is the number 1
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        String body = "{\"alternativeFound\": 1, \"bikeId\": \"BIKE-ALT\", \"bikeModel\": \"Aero Road 700\"}";
        var operation = post("/api/bike-leasing/{applicationId}/clarify-alternative", pathVar)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);

        // when: the request is performed
        MvcResult result = mockMvc.perform(operation).andReturn();

        // then: it is an unreadable request and never reaches the use case
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getContentType()).contains("application/problem+json");
        verifyNoInteractions(useCase);
    }
}
