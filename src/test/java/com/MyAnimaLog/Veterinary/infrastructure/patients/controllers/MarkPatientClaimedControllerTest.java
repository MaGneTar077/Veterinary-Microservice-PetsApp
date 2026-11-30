package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.ClaimedPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.MarkPatientClaimedUseCase;
import com.MyAnimaLog.Veterinary.infrastructure.config.GlobalExceptionHandler;
import com.MyAnimaLog.Veterinary.infrastructure.security.ImportSecurityConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MarkPatientClaimedController.class)
@Import(GlobalExceptionHandler.class)
@ImportSecurityConfig
class MarkPatientClaimedControllerTest {

    private static final String HEADER = "X-Internal-Api-Key";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private MarkPatientClaimedUseCase markPatientClaimedUseCase;

    @Value("${app.security.internal-api-key}")
    private String internalApiKey;

    private UUID veterinaryId;
    private UUID petId;
    private ClaimedPatientRequest request;

    private String url() {
        return "/internal/veterinaries/" + veterinaryId + "/patients/" + petId + "/claimed";
    }

    @Test
    void markClaimed_shouldReturn401_whenInternalApiKeyIsMissing() throws Exception {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
        request = ClaimedPatientRequest.builder().userId(UUID.randomUUID()).build();

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void markClaimed_shouldReturn204_andDelegateToTheUseCase() throws Exception {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        request = ClaimedPatientRequest.builder()
                .userId(userId)
                .ownerContact(OwnerContactDto.builder().fullName("Laura Pérez").phone("+573001234567").build())
                .build();

        mockMvc.perform(post(url())
                        .header(HEADER, internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

        verify(markPatientClaimedUseCase).markClaimed(eq(veterinaryId), eq(petId), any(ClaimedPatientRequest.class));
    }
}
