package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.GenerateClaimInvitationResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.GenerateClaimInvitationUseCase;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.AlreadyClaimedException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.PatientNotFoundException;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.TenantMismatchException;
import com.MyAnimaLog.Veterinary.infrastructure.config.GlobalExceptionHandler;
import com.MyAnimaLog.Veterinary.infrastructure.security.ImportSecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = GenerateClaimInvitationController.class)
@Import(GlobalExceptionHandler.class)
@ImportSecurityConfig
class GenerateClaimInvitationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GenerateClaimInvitationUseCase generateClaimInvitationUseCase;

    private UUID veterinaryId;
    private UUID petId;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
    }

    private String url() {
        return "/api/veterinary/" + veterinaryId + "/patients/" + petId + "/claim-invitation";
    }

    @Test
    void generate_shouldReturn200_withTheInviteLink() throws Exception {
        when(generateClaimInvitationUseCase.generate(veterinaryId, petId)).thenReturn(
                GenerateClaimInvitationResponse.builder()
                        .inviteLink("https://myanimalog.invalid/claim/abc123")
                        .expiresAt(OffsetDateTime.parse("2026-12-12T15:00:00Z"))
                        .claimStatus("INVITED")
                        .build());

        mockMvc.perform(post(url()).with(csrf()).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteLink").value("https://myanimalog.invalid/claim/abc123"))
                .andExpect(jsonPath("$.claimStatus").value("INVITED"));
    }

    @Test
    void generate_shouldReturn404_whenThePatientIsNotAWalkInOfThisClinic() throws Exception {
        when(generateClaimInvitationUseCase.generate(any(), any())).thenThrow(new PatientNotFoundException());

        mockMvc.perform(post(url()).with(csrf()).with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PATIENT_NOT_FOUND"));
    }

    @Test
    void generate_shouldReturn409_whenAlreadyClaimed() throws Exception {
        when(generateClaimInvitationUseCase.generate(any(), any())).thenThrow(new AlreadyClaimedException());

        mockMvc.perform(post(url()).with(csrf()).with(jwt()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CLAIMED"));
    }

    @Test
    void generate_shouldReturn409_whenTheClinicIsNotActive() throws Exception {
        when(generateClaimInvitationUseCase.generate(any(), any())).thenThrow(new ClinicNotActiveException());

        mockMvc.perform(post(url()).with(csrf()).with(jwt()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLINIC_NOT_ACTIVE"));
    }

    @Test
    void generate_shouldReturn403_whenTheClinicTokenIsForAnotherVeterinary() throws Exception {
        when(generateClaimInvitationUseCase.generate(any(), any())).thenThrow(new TenantMismatchException());

        mockMvc.perform(post(url()).with(csrf()).with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));
    }

    @Test
    void generate_shouldReturn401_whenNoTokenIsPresent() throws Exception {
        mockMvc.perform(post(url()).with(csrf()))
                .andExpect(status().isUnauthorized());
    }
}
