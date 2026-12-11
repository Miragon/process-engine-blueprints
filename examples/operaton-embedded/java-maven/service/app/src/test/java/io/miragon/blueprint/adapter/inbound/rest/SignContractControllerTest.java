package io.miragon.blueprint.adapter.inbound.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.miragon.blueprint.application.port.inbound.SignContractUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(SignContractController.class)
class SignContractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SignContractUseCase useCase;

    @Test
    @DisplayName("customer signs the contract")
    void customerSignsTheContract() throws Exception {

        // given: a valid application-id path variable & rest-operation
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        MockHttpServletRequestBuilder operation = post("/api/bike-leasing/{applicationId}/sign-contract", pathVar);

        // when: the request is performed
        MvcResult response = mockMvc.perform(operation).andReturn();

        // then: the use case is invoked and the response is 202 Accepted
        assertThat(response.getResponse().getStatus()).isEqualTo(202);
        verify(useCase).signContract(ApplicationId.of(pathVar));
        verifyNoMoreInteractions(useCase);
    }

    @Test
    @DisplayName("a contract that cannot be signed answers 409")
    void aContractThatCannotBeSignedAnswers409() throws Exception {

        // given: the application has no contract to sign
        String pathVar = "123e4567-e89b-12d3-a456-426614174000";
        doThrow(new TransitionNotAllowedException("Application " + pathVar + " cannot sign the contract in status ORDERED"))
                .when(useCase).signContract(any());
        MockHttpServletRequestBuilder operation = post("/api/bike-leasing/{applicationId}/sign-contract", pathVar);

        // when: the request is performed
        MvcResult response = mockMvc.perform(operation).andReturn();

        // then: the response is 409 Conflict with the reason
        assertThat(response.getResponse().getStatus()).isEqualTo(409);
        assertThat(response.getResponse().getContentAsString())
                .contains("Application " + pathVar + " cannot sign the contract in status ORDERED");
    }
}
