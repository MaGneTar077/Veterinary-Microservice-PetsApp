package com.MyAnimaLog.Veterinary.application.patients.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/** WALKIN_CONTRATO.md §6.1. {@code claimInvitationExpiresAt} siempre {@code null}: recién creada, sin invitación todavía. */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WalkInPatientResponse {
    private UUID petId;
    private String claimStatus;
    private OffsetDateTime claimInvitationExpiresAt;
    private OwnerContactDto ownerContact;
}
