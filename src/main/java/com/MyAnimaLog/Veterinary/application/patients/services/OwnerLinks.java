package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.ports.out.UserVeterinaryLinkRepositoryPort;
import com.MyAnimaLog.Veterinary.domain.patients.enums.LinkStatus;
import com.MyAnimaLog.Veterinary.domain.patients.model.UserVeterinaryLink;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Crea o reactiva la vinculación {@code LINKED} de un dueño con una clínica, refrescando el
 * snapshot de contacto. Extraído de {@code LinkToVeterinaryService.upsertLink} (Fase 4A) para que
 * {@code MarkPatientClaimedService} (Fase 4B, WALKIN_CONTRATO.md §7) reuse exactamente la misma
 * regla de reactivación en vez de duplicarla.
 */
public final class OwnerLinks {

    private OwnerLinks() {
    }

    /**
     * Reactiva la fila que ya existía (mismo {@code id}) si el dueño se había desvinculado antes,
     * en vez de insertar otra: el índice único parcial {@code ux_link_active_user_vet} no admite dos
     * filas {@code LINKED} del par. No guarda — el caller decide cuándo (y si) persistir, para poder
     * seguir siendo idempotente sin un escritura de más.
     */
    public static UserVeterinaryLink linkOwner(UserVeterinaryLinkRepositoryPort linkRepositoryPort,
                                                UUID userId, UUID veterinaryId,
                                                String ownerName, String ownerEmail, String ownerPhone,
                                                LocalDateTime now) {
        UserVeterinaryLink base = linkRepositoryPort.findLatestLink(userId, veterinaryId)
                .map(existing -> existing.toBuilder().build())
                .orElseGet(() -> UserVeterinaryLink.builder()
                        .id(UUID.randomUUID())
                        .userId(userId)
                        .veterinaryId(veterinaryId)
                        .build());

        return base.toBuilder()
                .status(LinkStatus.LINKED)
                .linkedAt(now)
                .unlinkedAt(null)
                .ownerName(ownerName)
                .ownerEmail(ownerEmail)
                .ownerPhone(ownerPhone)
                .build();
    }
}
