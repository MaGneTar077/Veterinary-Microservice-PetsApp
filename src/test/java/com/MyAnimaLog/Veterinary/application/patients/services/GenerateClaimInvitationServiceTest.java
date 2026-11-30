package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.clinic.ports.out.VeterinaryRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.dto.GenerateClaimInvitationResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.services.VeterinaryAuthorizationService;
import com.MyAnimaLog.Veterinary.domain.clinic.enums.VeterinaryStatus;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.clinic.model.Veterinary;
import com.MyAnimaLog.Veterinary.domain.patients.enums.ConsentStatus;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.AlreadyClaimedException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.PatientNotFoundException;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GenerateClaimInvitationServiceTest {

    @Mock
    private VeterinaryAuthorizationService authorizationService;

    @Mock
    private VeterinaryRepositoryPort veterinaryRepositoryPort;

    @Mock
    private VeterinaryPatientRepositoryPort patientRepositoryPort;

    @Mock
    private PetsServicePort petsServicePort;

    @InjectMocks
    private GenerateClaimInvitationService generateClaimInvitationService;

    private UUID veterinaryId;
    private UUID petId;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
        setField(generateClaimInvitationService, "claimBaseUrl", "https://myanimalog.invalid/claim");

        when(veterinaryRepositoryPort.findById(veterinaryId)).thenReturn(Optional.of(
                Veterinary.builder().id(veterinaryId).status(VeterinaryStatus.ACTIVE).build()));
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)).thenReturn(Optional.of(
                VeterinaryPatient.builder().id(UUID.randomUUID()).veterinaryId(veterinaryId).petId(petId)
                        .origin(PatientOrigin.REGISTERED_BY_CLINIC).consentStatus(ConsentStatus.GRANTED)
                        .build()));
    }

    @Test
    void generate_shouldReturnTheInviteLink_builtWithTheClaimBaseUrl() {
        OffsetDateTime expiresAt = OffsetDateTime.parse("2026-12-12T15:00:00Z");
        when(petsServicePort.generateClaimInvitation(petId, veterinaryId)).thenReturn(
                new PetsServicePort.ClaimInvitationResult("abc123", expiresAt, "INVITED"));

        GenerateClaimInvitationResponse response = generateClaimInvitationService.generate(veterinaryId, petId);

        assertThat(response.getInviteLink()).isEqualTo("https://myanimalog.invalid/claim/abc123");
        assertThat(response.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(response.getClaimStatus()).isEqualTo("INVITED");
    }

    @Test
    void generate_shouldBuildALinkWithoutDomain_whenClaimBaseUrlIsBlank() {
        setField(generateClaimInvitationService, "claimBaseUrl", "");
        when(petsServicePort.generateClaimInvitation(petId, veterinaryId)).thenReturn(
                new PetsServicePort.ClaimInvitationResult("abc123", OffsetDateTime.now(), "INVITED"));

        GenerateClaimInvitationResponse response = generateClaimInvitationService.generate(veterinaryId, petId);

        assertThat(response.getInviteLink()).isEqualTo("/abc123");
    }

    @Test
    void generate_shouldThrowPatientNotFound_whenThePetIsNotAWalkInPatientOfThisClinic() {
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> generateClaimInvitationService.generate(veterinaryId, petId))
                .isInstanceOf(PatientNotFoundException.class);
    }

    @Test
    void generate_shouldThrowPatientNotFound_whenThePatientRowIsSharedByOwnerInstead() {
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)).thenReturn(Optional.of(
                VeterinaryPatient.builder().id(UUID.randomUUID()).veterinaryId(veterinaryId).petId(petId)
                        .origin(PatientOrigin.SHARED_BY_OWNER).consentStatus(ConsentStatus.GRANTED)
                        .grantedBy(UUID.randomUUID())
                        .build()));

        assertThatThrownBy(() -> generateClaimInvitationService.generate(veterinaryId, petId))
                .isInstanceOf(PatientNotFoundException.class);
    }

    @Test
    void generate_shouldThrowClinicNotActive_whenTheClinicIsNotActive() {
        when(veterinaryRepositoryPort.findById(veterinaryId)).thenReturn(Optional.of(
                Veterinary.builder().id(veterinaryId).status(VeterinaryStatus.SUSPENDED).build()));

        assertThatThrownBy(() -> generateClaimInvitationService.generate(veterinaryId, petId))
                .isInstanceOf(ClinicNotActiveException.class);
    }

    @Test
    void generate_shouldPropagateAlreadyClaimed_whenPetsReportsIt() {
        when(petsServicePort.generateClaimInvitation(petId, veterinaryId))
                .thenThrow(new AlreadyClaimedException());

        assertThatThrownBy(() -> generateClaimInvitationService.generate(veterinaryId, petId))
                .isInstanceOf(AlreadyClaimedException.class);
    }
}
