package com.MyAnimaLog.Veterinary.application.patients.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** WALKIN_CONTRATO.md §7. {@code userId} es el dueño que reclamó la mascota, nunca del body de un usuario final. */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ClaimedPatientRequest {
    private UUID userId;
    private OwnerContactDto ownerContact;
}
