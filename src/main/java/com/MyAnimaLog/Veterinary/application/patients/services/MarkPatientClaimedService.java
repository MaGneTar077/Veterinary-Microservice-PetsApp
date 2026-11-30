package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.dto.ClaimedPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.MarkPatientClaimedUseCase;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.UserVeterinaryLinkRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Pets llama acá después de confirmar un reclamo (WALKIN_CONTRATO.md §7): crea o reactiva el
 * vínculo del dueño con la clínica (reusando {@link OwnerLinks}, el mismo camino que
 * {@code LinkToVeterinaryService} de la 4A) y le asigna el {@code grantedBy} al paciente walk-in
 * que hasta ahora no tenía dueño.
 *
 * <p><strong>Idempotente</strong>: si el dueño ya está vinculado y el paciente ya tiene
 * {@code grantedBy}, no escribe nada. No hay ningún caso de error — ni el vínculo ni el paciente
 * son obligatorios para responder {@code 204} (una fila de paciente que ya no existe, p. ej. porque
 * se borró del lado de Pets, no debería bloquear esta llamada).
 */
@Service
@RequiredArgsConstructor
public class MarkPatientClaimedService implements MarkPatientClaimedUseCase {

    private final UserVeterinaryLinkRepositoryPort linkRepositoryPort;
    private final VeterinaryPatientRepositoryPort patientRepositoryPort;

    @Override
    @Transactional
    public void markClaimed(UUID veterinaryId, UUID petId, ClaimedPatientRequest request) {
        UUID userId = request.getUserId();
        OwnerContactDto contact = request.getOwnerContact();

        if (linkRepositoryPort.findActiveLink(userId, veterinaryId).isEmpty()) {
            linkRepositoryPort.save(OwnerLinks.linkOwner(linkRepositoryPort, userId, veterinaryId,
                    contact == null ? null : contact.getFullName(),
                    contact == null ? null : contact.getEmail(),
                    contact == null ? null : contact.getPhone(),
                    LocalDateTime.now()));
        }

        patientRepositoryPort.findByVeterinaryIdAndPetId(veterinaryId, petId)
                .filter(patient -> patient.getGrantedBy() == null)
                .ifPresent(patient -> patientRepositoryPort.save(
                        patient.toBuilder().grantedBy(userId).build()));
    }
}
