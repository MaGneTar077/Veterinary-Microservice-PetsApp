package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.WalkInPatientUseCase;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.OwnerContactRequiredException;
import com.MyAnimaLog.Veterinary.domain.security.Permission;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.ExternalServiceUnavailableException;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.InsufficientPermissionException;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.TenantMismatchException;
import com.MyAnimaLog.Veterinary.infrastructure.config.GlobalExceptionHandler;
import com.MyAnimaLog.Veterinary.infrastructure.security.ImportSecurityConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = WalkInPatientController.class)
@Import(GlobalExceptionHandler.class)
@ImportSecurityConfig
class WalkInPatientControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private WalkInPatientUseCase walkInPatientUseCase;

    private UUID veterinaryId;
    private WalkInPatientRequest request;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        request = WalkInPatientRequest.builder()
                .pet(WalkInPatientRequest.Pet.builder().name("Luna").species("DOG").build())
                .owner(OwnerContactDto.builder().fullName("Laura Pérez").phone("+573001234567").build())
                .build();
    }

    private String url() {
        return "/api/veterinary/" + veterinaryId + "/patients/walk-in";
    }

    @Test
    void register_shouldReturn201_withTheCreatedPatient() throws Exception {
        UUID petId = UUID.randomUUID();
        when(walkInPatientUseCase.register(eq(veterinaryId), any(WalkInPatientRequest.class)))
                .thenReturn(WalkInPatientResponse.builder()
                        .petId(petId)
                        .claimStatus("UNCLAIMED")
                        .claimInvitationExpiresAt(null)
                        .ownerContact(OwnerContactDto.builder().fullName("Laura Pérez").phone("+573001234567").build())
                        .build());

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.petId").value(petId.toString()))
                .andExpect(jsonPath("$.claimStatus").value("UNCLAIMED"))
                .andExpect(jsonPath("$.claimInvitationExpiresAt").doesNotExist())
                .andExpect(jsonPath("$.ownerContact.fullName").value("Laura Pérez"));
    }

    @Test
    void register_shouldReturn403_whenCallerLacksPermission() throws Exception {
        when(walkInPatientUseCase.register(any(), any()))
                .thenThrow(new InsufficientPermissionException(Permission.PATIENT_REGISTER));

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSION"));
    }

    /** Multi-tenant: un token de clínica para OTRA clínica, pero esta ruta. */
    @Test
    void register_shouldReturn403_whenTheClinicTokenIsForAnotherVeterinary() throws Exception {
        when(walkInPatientUseCase.register(any(), any())).thenThrow(new TenantMismatchException());

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));
    }

    @Test
    void register_shouldReturn409_whenTheClinicIsNotActive() throws Exception {
        when(walkInPatientUseCase.register(any(), any())).thenThrow(new ClinicNotActiveException());

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLINIC_NOT_ACTIVE"));
    }

    @Test
    void register_shouldReturn400_whenOwnerContactHasNoPhoneOrEmail() throws Exception {
        when(walkInPatientUseCase.register(any(), any())).thenThrow(new OwnerContactRequiredException());

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OWNER_CONTACT_REQUIRED"));
    }

    @Test
    void register_shouldReturn503_whenPetsIsDown() throws Exception {
        when(walkInPatientUseCase.register(any(), any()))
                .thenThrow(new ExternalServiceUnavailableException("Pets walk-in pet creation failed"));

        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf())
                        .with(jwt()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_SERVICE_UNAVAILABLE"));
    }

    @Test
    void register_shouldReturn401_whenNoTokenIsPresent() throws Exception {
        mockMvc.perform(post(url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }
}
