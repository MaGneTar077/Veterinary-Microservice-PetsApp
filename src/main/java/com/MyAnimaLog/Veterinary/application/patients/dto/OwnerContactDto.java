package com.MyAnimaLog.Veterinary.application.patients.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * El contacto temporal del dueño de un paciente walk-in (WALKIN_CONTRATO.md §4.1/§6.3). Solo viaja
 * en respuestas de la clínica que registró la mascota y nunca cuando {@code claimStatus=CLAIMED}.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class OwnerContactDto {
    private String fullName;
    private String phone;
    private String email;
}
