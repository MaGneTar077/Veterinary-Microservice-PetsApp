package com.MyAnimaLog.Veterinary.application.patients.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** {@code veterinaryId} sale del token y la ruta, nunca del cuerpo (WALKIN_CONTRATO.md §6.1). */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WalkInPatientRequest {

    private Pet pet;
    private OwnerContactDto owner;

    /** Exactamente los campos que Pets ya exige para crear una mascota; no se inventa ninguno. */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Pet {
        private String name;
        private String species;
        private String breed;
        private String sex;
        private LocalDate birthDate;
    }
}
