package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.clinic.ports.out.VeterinaryRepositoryPort;
import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.WalkInPatientUseCase;
import com.MyAnimaLog.Veterinary.application.patients.ports.out.VeterinaryPatientRepositoryPort;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.application.shared.services.VeterinaryAuthorizationService;
import com.MyAnimaLog.Veterinary.domain.clinic.enums.VeterinaryStatus;
import com.MyAnimaLog.Veterinary.domain.clinic.exceptions.ClinicNotActiveException;
import com.MyAnimaLog.Veterinary.domain.clinic.model.Veterinary;
import com.MyAnimaLog.Veterinary.domain.patients.enums.ConsentStatus;
import com.MyAnimaLog.Veterinary.domain.patients.enums.PatientOrigin;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.OwnerContactRequiredException;
import com.MyAnimaLog.Veterinary.domain.patients.model.VeterinaryPatient;
import com.MyAnimaLog.Veterinary.domain.security.Permission;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.VeterinaryNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * La clínica registra la mascota de un dueño que no tiene la app (WALKIN_CONTRATO.md §6.1): crea
 * la mascota en Pets sin dueño real ({@code grantedBy = null}) y una fila {@code GRANTED} en
 * {@code veterinary_patients} con {@code origin = REGISTERED_BY_CLINIC}, para que la clínica ya
 * pueda atenderla.
 *
 * <p>Permiso: {@code PATIENT_REGISTER} — el mismo mínimo que ya tienen los 5 roles de clínica
 * (recepción y personal clínico) para registrar pacientes; no hace falta uno nuevo.
 *
 * <p>El contacto del dueño se valida acá <strong>antes</strong> de llamar a Pets (evita una llamada
 * HTTP inútil); Pets puede rechazarlo igual con el mismo código si hay una carrera de validación
 * entre los dos servicios, ver {@code PetsServiceRestAdapter}.
 */
@Service
@RequiredArgsConstructor
public class WalkInPatientService implements WalkInPatientUseCase {

    private final VeterinaryAuthorizationService authorizationService;
    private final VeterinaryRepositoryPort veterinaryRepositoryPort;
    private final VeterinaryPatientRepositoryPort patientRepositoryPort;
    private final PetsServicePort petsServicePort;

    @Override
    @Transactional
    public WalkInPatientResponse register(UUID veterinaryId, WalkInPatientRequest request) {
        authorizationService.require(veterinaryId, Permission.PATIENT_REGISTER);

        Veterinary veterinary = veterinaryRepositoryPort.findById(veterinaryId)
                .orElseThrow(VeterinaryNotFoundException::new);
        if (veterinary.getStatus() != VeterinaryStatus.ACTIVE) {
            throw new ClinicNotActiveException();
        }

        PetsServicePort.OwnerContact owner = validateOwnerContact(request);
        PetsServicePort.WalkInPetRequest pet = toPetRequest(request);

        PetsServicePort.WalkInPetResult result = petsServicePort.createWalkInPet(veterinaryId, pet, owner);

        LocalDateTime now = LocalDateTime.now();
        patientRepositoryPort.save(VeterinaryPatient.builder()
                .id(UUID.randomUUID())
                .veterinaryId(veterinaryId)
                .petId(result.petId())
                .origin(PatientOrigin.REGISTERED_BY_CLINIC)
                .consentStatus(ConsentStatus.GRANTED)
                .grantedBy(null)
                .grantedAt(now)
                .createdAt(now)
                .petName(pet.name())
                .species(pet.species())
                .build());

        return WalkInPatientResponse.builder()
                .petId(result.petId())
                .claimStatus(result.claimStatus())
                .claimInvitationExpiresAt(null)
                .ownerContact(toDto(result.ownerContact()))
                .build();
    }

    /** {@code fullName} obligatorio; al menos uno entre {@code phone} y {@code email} (WALKIN_CONTRATO.md §4.1). */
    private PetsServicePort.OwnerContact validateOwnerContact(WalkInPatientRequest request) {
        OwnerContactDto owner = request == null ? null : request.getOwner();
        String fullName = blankToNull(owner == null ? null : owner.getFullName());
        String phone = blankToNull(owner == null ? null : owner.getPhone());
        String email = blankToNull(owner == null ? null : owner.getEmail());
        if (fullName == null || (phone == null && email == null)) {
            throw new OwnerContactRequiredException();
        }
        return new PetsServicePort.OwnerContact(fullName, phone, email);
    }

    private PetsServicePort.WalkInPetRequest toPetRequest(WalkInPatientRequest request) {
        WalkInPatientRequest.Pet pet = request == null ? null : request.getPet();
        if (pet == null) {
            return new PetsServicePort.WalkInPetRequest(null, null, null, null, null);
        }
        return new PetsServicePort.WalkInPetRequest(
                pet.getName(), pet.getSpecies(), pet.getBreed(), pet.getSex(), pet.getBirthDate());
    }

    private OwnerContactDto toDto(PetsServicePort.OwnerContact contact) {
        if (contact == null) {
            return null;
        }
        return OwnerContactDto.builder()
                .fullName(contact.fullName())
                .phone(contact.phone())
                .email(contact.email())
                .build();
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
