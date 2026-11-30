package com.MyAnimaLog.Veterinary.application.patients.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/** WALKIN_CONTRATO.md §6.2. {@code inviteLink} se arma con {@code CLAIM_BASE_URL}; el token nunca viaja acá. */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GenerateClaimInvitationResponse {
    private String inviteLink;
    private OffsetDateTime expiresAt;
    private String claimStatus;
}
