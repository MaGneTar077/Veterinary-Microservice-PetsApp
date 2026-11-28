package com.MyAnimaLog.Veterinary.application.shared.ports.out;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lo que Veterinary necesita saber de Pets. Veterinary <strong>no guarda</strong> la mascota ni su
 * dueño: guarda el consentimiento ({@code veterinary_patients}) y le pregunta a Pets todo lo demás
 * cuando lo necesita.
 *
 * <p>A diferencia de {@link UserServicePort#getUsers(List)}, los métodos de acá
 * <strong>sí lanzan</strong> {@code ExternalServiceUnavailableException} (503) cuando Pets no
 * responde, y eso es a propósito: no son para enriquecer una respuesta, son para
 * <strong>autorizar</strong> (¿es esta persona la dueña de la mascota?) y para datos sin los cuales
 * la respuesta sería incorrecta. Degradar a "no sé" sería dejar pasar o mostrar datos falsos —
 * CONTRATOS_COMPARTIDOS.md §2: "si el servicio llamado no responde, el que llama responde 503,
 * nunca 'deja pasar'".
 */
public interface PetsServicePort {

    /**
     * {@code GET /internal/pets/{petId}/owner/{userId}} → {@code {isOwner}}. Para una sola mascota;
     * cuando son varias conviene {@link #getPets(List)}, que trae el {@code ownerId} de todas en una
     * llamada.
     */
    boolean isOwner(UUID petId, UUID userId);

    /**
     * {@code POST /internal/pets/batch} con {@code {ids}} → los datos de esas mascotas, indexados
     * por id. <strong>Una sola llamada por página</strong>, nunca una por fila.
     *
     * <p>Un id que Pets no conozca simplemente no aparece en el mapa; el caller decide qué
     * significa eso (al compartir, que falte es tan rechazable como que sea de otra persona).
     */
    Map<UUID, PetInfo> getPets(List<UUID> petIds);

    /**
     * {@code POST /internal/pets/walk-in} (WALKIN_CONTRATO.md §4.1): crea la mascota en nombre de la
     * clínica, sin dueño. Lanza {@code OwnerContactRequiredException}/{@code InvalidPhoneException}/
     * {@code InvalidWalkInPetException} si Pets rechaza los datos, y
     * {@code ExternalServiceUnavailableException} (503) ante cualquier otra falla.
     */
    WalkInPetResult createWalkInPet(UUID veterinaryId, WalkInPetRequest pet, OwnerContact owner);

    /**
     * {@code POST /internal/pets/{petId}/claim-invitation} (WALKIN_CONTRATO.md §4.2): genera (o
     * reenvía) la invitación de reclamo. Lanza {@code PatientNotFoundException} (404, mascota de
     * otra clínica o inexistente) o {@code AlreadyClaimedException} (409) si Pets los reporta, y
     * {@code ExternalServiceUnavailableException} (503) ante cualquier otra falla.
     */
    ClaimInvitationResult generateClaimInvitation(UUID petId, UUID veterinaryId);

    /**
     * {@code ownerId} es {@code null} en una mascota registrada por una clínica que todavía nadie
     * reclamó (Fase 4B). {@code claimInvitationExpiresAt}/{@code ownerContact} solo vienen cuando
     * {@code claimStatus != CLAIMED} (WALKIN_CONTRATO.md §4.3); nunca se loguean ni se exponen fuera
     * de la clínica que registró la mascota.
     */
    record PetInfo(UUID id, UUID ownerId, String name, String species, String breed, String sex,
                    LocalDate birthDate, String photoUrl, UUID createdByVeterinaryId,
                    String claimStatus, OffsetDateTime claimInvitationExpiresAt,
                    OwnerContact ownerContact) {
    }

    /** Datos mínimos del dueño temporal: {@code fullName} obligatorio, {@code phone}/{@code email} al menos uno. */
    record OwnerContact(String fullName, String phone, String email) {
    }

    /** {@code pet}: exactamente los campos que Pets ya exige para crear una mascota, sin inventar nada. */
    record WalkInPetRequest(String name, String species, String breed, String sex, LocalDate birthDate) {
    }

    record WalkInPetResult(UUID petId, String claimStatus, OwnerContact ownerContact) {
    }

    /** {@code token} solo se devuelve en esta llamada, una vez (WALKIN_CONTRATO.md §4.2). */
    record ClaimInvitationResult(String token, OffsetDateTime expiresAt, String claimStatus) {
    }
}
