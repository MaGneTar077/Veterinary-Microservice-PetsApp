package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.clinic.ports.out.VeterinaryRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.dto.GenerateClaimInvitationResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.GenerateClaimInvitationUseCase;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.services.VeterinaryAuthorizationService;
import com.MyAnimaLog.Veterinary.domain.clinic.enums.VeterinaryStatus;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.PatientNotFoundException;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import com.MyAnimaLog.Veterinary.domain.security.Permission;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.VeterinaryNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Genera (o reenvía) la invitación de reclamo de un paciente walk-in (WALKIN_CONTRATO.md §6.2).
 * Solo la clínica que registró la mascota puede pedirla: la fila de {@code veterinary_patients}
 * tiene que existir, estar {@code GRANTED} y ser {@code REGISTERED_BY_CLINIC} — si no, mismo
 * {@code 404 PATIENT_NOT_FOUND} que cualquier otro paciente que no es de esta clínica, para no
 * revelar si existe en otro lado.
 */
@Service
@RequiredArgsConstructor
public class GenerateClaimInvitationService implements GenerateClaimInvitationUseCase {

    private final VeterinaryAuthorizationService authorizationService;
    private final VeterinaryRepositoryPort veterinaryRepositoryPort;
    private final VeterinaryPatientRepositoryPort patientRepositoryPort;
    private final PetsServicePort petsServicePort;

    @Value("${app.claim.base-url}")
    private String claimBaseUrl;

    @Override
    public GenerateClaimInvitationResponse generate(UUID veterinaryId, UUID petId) {
        authorizationService.require(veterinaryId, Permission.PATIENT_REGISTER);

        if (veterinaryRepositoryPort.findById(veterinaryId)
                .map(veterinary -> veterinary.getStatus() != VeterinaryStatus.ACTIVE)
                .orElseThrow(VeterinaryNotFoundException::new)) {
            throw new ClinicNotActiveException();
        }

        patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)
                .filter(VeterinaryPatient::isGranted)
                .filter(patient -> patient.getOrigin() == PatientOrigin.REGISTERED_BY_CLINIC)
                .orElseThrow(PatientNotFoundException::new);

        PetsServicePort.ClaimInvitationResult result =
                petsServicePort.generateClaimInvitation(petId, veterinaryId);

        return GenerateClaimInvitationResponse.builder()
                .inviteLink(buildLink(result.token()))
                .expiresAt(result.expiresAt())
                .claimStatus(result.claimStatus())
                .build();
    }

    /** {@code {CLAIM_BASE_URL}/{token}} (WALKIN_CONTRATO.md §6.2); vacía = enlace sin dominio, igual que LINK_BASE_URL. */
    private String buildLink(String token) {
        return claimBaseUrl + "/" + token;
    }
}
