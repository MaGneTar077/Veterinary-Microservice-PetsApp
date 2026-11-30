package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.dto.ListVeterinaryPatientsResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.UserVeterinaryLinkRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.UserServicePort;
import com.MyAnimaLog.Veterinary.application.shared.services.VeterinaryAuthorizationService;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.model.UserVeterinaryLink;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.ExternalServiceUnavailableException;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ListVeterinaryPatientsServiceTest {

    @Mock
    private VeterinaryAuthorizationService authorizationService;
    @Mock
    private VeterinaryPatientRepositoryPort patientRepositoryPort;
    @Mock
    private UserVeterinaryLinkRepositoryPort linkRepositoryPort;
    @Mock
    private PetsServicePort petsServicePort;
    @Mock
    private UserServicePort userServicePort;

    @InjectMocks
    private ListVeterinaryPatientsService listVeterinaryPatientsService;

    @Captor
    private ArgumentCaptor<UserVeterinaryLink> linkCaptor;

    private UUID veterinaryId;
    private UUID petId;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
    }

    private VeterinaryPatient patient() {
        return VeterinaryPatient.builder()
                .id(UUID.randomUUID())
                .veterinaryId(veterinaryId)
                .petId(petId)
                .grantedAt(LocalDateTime.now())
                .build();
    }

    @Test
    void list_shouldUseLivePetsDataInOneBatchCall() {
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(patient()), 1));
        when(petsServicePort.getPets(List.of(petId))).thenReturn(Map.of(petId,
                new PetsServicePort.PetInfo(petId, UUID.randomUUID(), "Max", "DOG", "Criollo",
                        "MALE", LocalDate.of(2021, 5, 10), "https://cdn/max.png", null, "CLAIMED", null, null)));

        ListVeterinaryPatientsResponse response = listVeterinaryPatientsService.list(veterinaryId, null, null);

        assertThat(response.getItems()).hasSize(1);
        assertThat(response.getItems().get(0).getName()).isEqualTo("Max");
        assertThat(response.getTotal()).isEqualTo(1);
    }

    @Test
    void list_shouldIncludeWalkInFields_forAWalkInPatient() {
        VeterinaryPatient walkIn = patient().toBuilder().origin(PatientOrigin.REGISTERED_BY_CLINIC).build();
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(walkIn), 1));
        when(petsServicePort.getPets(List.of(petId))).thenReturn(Map.of(petId,
                new PetsServicePort.PetInfo(petId, null, "Luna", "DOG", null, null, null, null, veterinaryId,
                        "UNCLAIMED", null,
                        new PetsServicePort.OwnerContact("Laura Pérez", "+573001234567", null))));

        ListVeterinaryPatientsResponse response = listVeterinaryPatientsService.list(veterinaryId, null, null);

        ListVeterinaryPatientsResponse.Patient dto = response.getItems().get(0);
        assertThat(dto.getOrigin()).isEqualTo("REGISTERED_BY_CLINIC");
        assertThat(dto.getClaimStatus()).isEqualTo("UNCLAIMED");
        assertThat(dto.getOwnerContact().getFullName()).isEqualTo("Laura Pérez");
    }

    /** WALKIN_CONTRATO.md §7 (límite conocido): repara el vínculo si "claimed" nunca llegó a crearlo. */
    @Test
    void list_shouldReconcileTheLink_whenPetsReportsClaimed_butThereIsNoActiveLinkYet() {
        UUID ownerId = UUID.randomUUID();
        VeterinaryPatient walkIn = patient().toBuilder()
                .origin(PatientOrigin.REGISTERED_BY_CLINIC).grantedBy(null).build();
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(walkIn), 1));
        when(petsServicePort.getPets(List.of(petId))).thenReturn(Map.of(petId,
                new PetsServicePort.PetInfo(petId, ownerId, "Luna", "DOG", null, null, null, null, veterinaryId,
                        "CLAIMED", null, null)));
        when(linkRepositoryPort.findActiveLink(ownerId, veterinaryId)).thenReturn(Optional.empty());
        when(linkRepositoryPort.findLatestLink(ownerId, veterinaryId)).thenReturn(Optional.empty());
        when(userServicePort.getUsers(List.of(ownerId))).thenReturn(Map.of(ownerId,
                new UserServicePort.UserInfo(ownerId, "laura@correo.com", true, "Laura Pérez")));

        listVeterinaryPatientsService.list(veterinaryId, null, null);

        verify(linkRepositoryPort).save(linkCaptor.capture());
        assertThat(linkCaptor.getValue().getOwnerName()).isEqualTo("Laura Pérez");
        verify(patientRepositoryPort).save(any(VeterinaryPatient.class));
    }

    @Test
    void list_shouldNotReconcile_whenAlreadyLinked() {
        UUID ownerId = UUID.randomUUID();
        VeterinaryPatient walkIn = patient().toBuilder()
                .origin(PatientOrigin.REGISTERED_BY_CLINIC).grantedBy(ownerId).build();
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(walkIn), 1));
        when(petsServicePort.getPets(List.of(petId))).thenReturn(Map.of(petId,
                new PetsServicePort.PetInfo(petId, ownerId, "Luna", "DOG", null, null, null, null, veterinaryId,
                        "CLAIMED", null, null)));
        when(linkRepositoryPort.findActiveLink(ownerId, veterinaryId)).thenReturn(Optional.of(
                UserVeterinaryLink.builder().id(UUID.randomUUID()).userId(ownerId).veterinaryId(veterinaryId).build()));

        listVeterinaryPatientsService.list(veterinaryId, null, null);

        verify(linkRepositoryPort, never()).save(any());
        verify(patientRepositoryPort, never()).save(any());
    }

    @Test
    void list_shouldOmitAPatientPetsCannotResolve() {
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(patient()), 1));
        when(petsServicePort.getPets(anyList())).thenReturn(Map.of());

        ListVeterinaryPatientsResponse response = listVeterinaryPatientsService.list(veterinaryId, null, null);

        assertThat(response.getItems()).isEmpty();
    }

    @Test
    void list_shouldPropagate503_whenPetsIsDown() {
        when(patientRepositoryPort.findGrantedByVeterinaryId(veterinaryId, 0, 20))
                .thenReturn(new VeterinaryPatientRepositoryPort.PatientsPage(List.of(patient()), 1));
        when(petsServicePort.getPets(anyList()))
                .thenThrow(new ExternalServiceUnavailableException("Pets service lookup failed"));

        assertThatThrownBy(() -> listVeterinaryPatientsService.list(veterinaryId, null, null))
                .isInstanceOf(ExternalServiceUnavailableException.class);
    }
}
