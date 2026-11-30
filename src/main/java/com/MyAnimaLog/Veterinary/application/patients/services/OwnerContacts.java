package com.MyAnimaLog.Veterinary.application.patients.services;

import com.MyAnimaLog.Veterinary.application.patients.dto.OwnerContactDto;
import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;

/**
 * {@link PetsServicePort.OwnerContact} (puerto) → {@link OwnerContactDto} (respuesta). Utilidad
 * estática compartida por {@code WalkInPatientService}, {@code ListVeterinaryPatientsService} y
 * {@code GetVeterinaryPatientService} para que el mapeo no diverja entre los tres.
 */
public final class OwnerContacts {

    private OwnerContacts() {
    }

    public static OwnerContactDto toDto(PetsServicePort.OwnerContact contact) {
        if (contact == null) {
            return null;
        }
        return OwnerContactDto.builder()
                .fullName(contact.fullName())
                .phone(contact.phone())
                .email(contact.email())
                .build();
    }
}
