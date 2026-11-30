package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.ports.out.UserVeterinaryLinkRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.UserServicePort;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Límite conocido de WALKIN_CONTRATO.md §7: si la llamada interna {@code claimed} de Pets falla
 * después de confirmar un reclamo, el dueño queda reclamando la mascota pero sin vínculo ni
 * {@code grantedBy} en Veterinary. Esta reconciliación lo repara al listar pacientes (la única
 * pantalla donde Veterinary ya llama a Pets en lote): si un paciente
 * {@code REGISTERED_BY_CLINIC} resulta {@code claimStatus=CLAIMED} con dueño y todavía no hay
 * vínculo {@code LINKED}, lo crea — exactamente el mismo camino que {@code claimed}
 * ({@link OwnerLinks}), nunca una segunda implementación.
 *
 * <p><strong>Best-effort</strong>: cualquier falla (User service caído, etc.) se loguea y se
 * ignora — una reconciliación fallida no puede romper el listado de pacientes, que es su única
 * razón de ser.
 */
public final class PatientClaimReconciler {

    private static final Logger log = LoggerFactory.getLogger(PatientClaimReconciler.class);
    private static final String CLAIMED = "CLAIMED";

    private PatientClaimReconciler() {
    }

    public static void reconcile(VeterinaryPatientRepositoryPort patientRepositoryPort,
                                  UserVeterinaryLinkRepositoryPort linkRepositoryPort,
                                  UserServicePort userServicePort,
                                  UUID veterinaryId, VeterinaryPatient patient, PetsServicePort.PetInfo pet) {
        if (patient.getOrigin() != PatientOrigin.REGISTERED_BY_CLINIC
                || !CLAIMED.equals(pet.claimStatus())
                || pet.ownerId() == null) {
            return;
        }
        UUID ownerId = pet.ownerId();
        try {
            if (linkRepositoryPort.findActiveLink(ownerId, veterinaryId).isPresent()) {
                return;
            }
            UserServicePort.UserInfo info = userServicePort.getUsers(List.of(ownerId)).get(ownerId);
            linkRepositoryPort.save(OwnerLinks.linkOwner(linkRepositoryPort, ownerId, veterinaryId,
                    info == null ? null : info.name(), info == null ? null : info.email(), null,
                    LocalDateTime.now()));

            if (patient.getGrantedBy() == null) {
                patientRepositoryPort.save(patient.toBuilder().grantedBy(ownerId).build());
            }
        } catch (RuntimeException ex) {
            log.warn("Best-effort claim reconciliation failed for veterinaryId={} petId={}",
                    veterinaryId, patient.getPetId(), ex);
        }
    }
}
