package com.MyAnimaLog.Veterinary.domain.patients.exceptions;

/** Pets rechazó los datos de la mascota walk-in (código {@code VALIDATION_ERROR}, reusado). */
public class InvalidWalkInPetException extends RuntimeException {

    public InvalidWalkInPetException() {
        super("Invalid walk-in pet data");
    }
}
