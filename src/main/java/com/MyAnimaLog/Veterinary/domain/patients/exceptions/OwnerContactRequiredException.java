package com.MyAnimaLog.Veterinary.domain.patients.exceptions;

/** El contacto del walk-in no trae nombre o no trae ni teléfono ni correo (WALKIN_CONTRATO.md §4.1). */
public class OwnerContactRequiredException extends RuntimeException {

    public OwnerContactRequiredException() {
        super("Owner full name and at least one of phone/email are required");
    }
}
