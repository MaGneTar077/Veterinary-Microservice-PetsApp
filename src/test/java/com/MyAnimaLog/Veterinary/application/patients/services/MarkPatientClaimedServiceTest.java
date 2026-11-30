package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.dto.ClaimedPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.UserVeterinaryLinkRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.domain.patients.enums.ConsentStatus;
import com.MyAnimaLog.Veterinary.domain.patients.enums.LinkStatus;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.model.UserVeterinaryLink;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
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

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MarkPatientClaimedServiceTest {

    @Mock
    private UserVeterinaryLinkRepositoryPort linkRepositoryPort;

    @Mock
    private VeterinaryPatientRepositoryPort patientRepositoryPort;

    @InjectMocks
    private MarkPatientClaimedService markPatientClaimedService;

    @Captor
    private ArgumentCaptor<UserVeterinaryLink> linkCaptor;

    @Captor
    private ArgumentCaptor<VeterinaryPatient> patientCaptor;

    private UUID veterinaryId;
    private UUID petId;
    private UUID userId;
    private ClaimedPatientRequest request;

    @BeforeEach
    void setUp() {
        veterinaryId = UUID.randomUUID();
        petId = UUID.randomUUID();
        userId = UUID.randomUUID();
        request = ClaimedPatientRequest.builder()
                .userId(userId)
                .ownerContact(OwnerContactDto.builder().fullName("Laura Pérez").phone("+573001234567").build())
                .build();
    }

    private VeterinaryPatient walkInPatient(UUID grantedBy) {
        return VeterinaryPatient.builder()
                .id(UUID.randomUUID()).veterinaryId(veterinaryId).petId(petId)
                .origin(PatientOrigin.REGISTERED_BY_CLINIC).consentStatus(ConsentStatus.GRANTED)
                .grantedBy(grantedBy).grantedAt(LocalDateTime.now())
                .build();
    }

    @Test
    void markClaimed_shouldCreateTheLink_andAssignTheOwnerToThePatient() {
        when(linkRepositoryPort.findActiveLink(userId, veterinaryId)).thenReturn(Optional.empty());
        when(linkRepositoryPort.findLatestLink(userId, veterinaryId)).thenReturn(Optional.empty());
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId))
                .thenReturn(Optional.of(walkInPatient(null)));

        markPatientClaimedService.markClaimed(veterinaryId, petId, request);

        verify(linkRepositoryPort).save(linkCaptor.capture());
        UserVeterinaryLink savedLink = linkCaptor.getValue();
        assertThat(savedLink.getStatus()).isEqualTo(LinkStatus.LINKED);
        assertThat(savedLink.getOwnerName()).isEqualTo("Laura Pérez");
        assertThat(savedLink.getOwnerPhone()).isEqualTo("+573001234567");

        verify(patientRepositoryPort).save(patientCaptor.capture());
        assertThat(patientCaptor.getValue().getGrantedBy()).isEqualTo(userId);
    }

    @Test
    void markClaimed_shouldBeIdempotent_whenAlreadyLinkedAndAlreadyAssigned() {
        when(linkRepositoryPort.findActiveLink(userId, veterinaryId)).thenReturn(Optional.of(
                UserVeterinaryLink.builder().id(UUID.randomUUID()).userId(userId).veterinaryId(veterinaryId)
                        .status(LinkStatus.LINKED).build()));
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId))
                .thenReturn(Optional.of(walkInPatient(userId)));

        markPatientClaimedService.markClaimed(veterinaryId, petId, request);

        verify(linkRepositoryPort, never()).save(org.mockito.ArgumentMatchers.any());
        verify(patientRepositoryPort, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void markClaimed_shouldNotFail_whenThePatientRowIsMissing() {
        when(linkRepositoryPort.findActiveLink(userId, veterinaryId)).thenReturn(Optional.empty());
        when(linkRepositoryPort.findLatestLink(userId, veterinaryId)).thenReturn(Optional.empty());
        when(patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)).thenReturn(Optional.empty());

        markPatientClaimedService.markClaimed(veterinaryId, petId, request);

        verify(linkRepositoryPort).save(org.mockito.ArgumentMatchers.any());
        verify(patientRepositoryPort, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
