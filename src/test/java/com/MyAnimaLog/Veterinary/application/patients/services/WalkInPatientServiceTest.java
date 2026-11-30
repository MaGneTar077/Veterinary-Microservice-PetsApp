package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.clinic.ports.out.VeterinaryRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.services.VeterinaryAuthorizationService;
import com.MyAnimaLog.Veterinary.domain.clinic.enums.VeterinaryStatus;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.clinic.model.Veterinary;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.OwnerContactRequiredException;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import com.MyAnimaLog.Veterinary.domain.security.Permission;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.ExternalServiceUnavailableException;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.InsufficientPermissionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WalkInPatientServiceTest {

    @Mock
    private VeterinaryAuthorizationService authorizationService;

    @Mock
    private VeterinaryRepositoryPort veterinaryRepositoryPort;

    @Mock
    private VeterinaryPatientRepositoryPort patientRepositoryPort;

    @Mock
    private PetsServicePort petsServicePort;

    @InjectMocks
    private WalkInPatientService walkInPatientService;

    @Captor
    private ArgumentCaptor<VeterinaryPatient> patientCaptor;

    private UUID veterinaryId;
    private Veterinary activeClinic;
    private WalkInPatientRequest validRequest;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        activeClinic = Veterinary.builder().id(veterinaryId).status(VeterinaryStatus.ACTIVE).build();
        validRequest = WalkInPatientRequest.builder()
                .pet(WalkInPatientRequest.Pet.builder().name("Luna").species("DOG").build())
                .owner(OwnerContactDto.builder().fullName("Laura Pérez").phone("+573001234567").build())
                .build();

        when(veterinaryRepositoryPort.findById(veterinaryId)).thenReturn(Optional.of(activeClinic));
    }

    @Test
    void register_shouldCreateTheWalkInPetInPets_andSaveAGrantedPatientRow() {
        UUID petId = UUID.randomUUID();
        when(petsServicePort.createWalkInPet(eq(veterinaryId), any(), any())).thenReturn(
                new PetsServicePort.WalkInPetResult(petId, "UNCLAIMED",
                        new PetsServicePort.OwnerContact("Laura Pérez", "+573001234567", null)));

        WalkInPatientResponse response = walkInPatientService.register(veterinaryId, validRequest);

        assertThat(response.getPetId()).isEqualTo(petId);
        assertThat(response.getClaimStatus()).isEqualTo("UNCLAIMED");
        assertThat(response.getClaimInvitationExpiresAt()).isNull();
        assertThat(response.getOwnerContact().getFullName()).isEqualTo("Laura Pérez");

        verify(patientRepositoryPort).save(patientCaptor.capture());
        VeterinaryPatient saved = patientCaptor.getValue();
        assertThat(saved.getVeterinaryId()).isEqualTo(veterinaryId);
        assertThat(saved.getPetId()).isEqualTo(petId);
        assertThat(saved.getOrigin()).isEqualTo(PatientOrigin.REGISTERED_BY_CLINIC);
        assertThat(saved.isGranted()).isTrue();
        assertThat(saved.getGrantedBy()).isNull();

        verify(authorizationService).require(veterinaryId, Permission.PATIENT_REGISTER);
    }

    @Test
    void register_shouldPropagate403_whenCallerLacksPermission() {
        doThrow(new InsufficientPermissionException(Permission.PATIENT_REGISTER))
                .when(authorizationService).require(veterinaryId, Permission.PATIENT_REGISTER);

        assertThatThrownBy(() -> walkInPatientService.register(veterinaryId, validRequest))
                .isInstanceOf(InsufficientPermissionException.class);

        verify(petsServicePort, never()).createWalkInPet(any(), any(), any());
    }

    @Test
    void register_shouldThrowClinicNotActive_whenTheClinicIsNotActive() {
        when(veterinaryRepositoryPort.findById(veterinaryId)).thenReturn(Optional.of(
                activeClinic.toBuilder().status(VeterinaryStatus.PENDING_DOCUMENTS).build()));

        assertThatThrownBy(() -> walkInPatientService.register(veterinaryId, validRequest))
                .isInstanceOf(ClinicNotActiveException.class);

        verify(petsServicePort, never()).createWalkInPet(any(), any(), any());
    }

    @Test
    void register_shouldThrowOwnerContactRequired_whenThereIsNoPhoneOrEmail() {
        WalkInPatientRequest request = WalkInPatientRequest.builder()
                .pet(WalkInPatientRequest.Pet.builder().name("Luna").species("DOG").build())
                .owner(OwnerContactDto.builder().fullName("Laura Pérez").build())
                .build();

        assertThatThrownBy(() -> walkInPatientService.register(veterinaryId, request))
                .isInstanceOf(OwnerContactRequiredException.class);

        verify(petsServicePort, never()).createWalkInPet(any(), any(), any());
        verify(patientRepositoryPort, never()).save(any());
    }

    @Test
    void register_shouldThrowOwnerContactRequired_whenFullNameIsMissing() {
        WalkInPatientRequest request = WalkInPatientRequest.builder()
                .pet(WalkInPatientRequest.Pet.builder().name("Luna").species("DOG").build())
                .owner(OwnerContactDto.builder().phone("+573001234567").build())
                .build();

        assertThatThrownBy(() -> walkInPatientService.register(veterinaryId, request))
                .isInstanceOf(OwnerContactRequiredException.class);
    }

    @Test
    void register_shouldPropagate503_whenPetsIsDown() {
        when(petsServicePort.createWalkInPet(eq(veterinaryId), any(), any()))
                .thenThrow(new ExternalServiceUnavailableException("down"));

        assertThatThrownBy(() -> walkInPatientService.register(veterinaryId, validRequest))
                .isInstanceOf(ExternalServiceUnavailableException.class);

        verify(patientRepositoryPort, never()).save(any());
    }
}
