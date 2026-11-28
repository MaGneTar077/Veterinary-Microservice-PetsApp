package com.MyAnimaLog.Veterinary.domain.patients.exceptions;

/** El teléfono de contacto del walk-in no es un número válido (WALKIN_CONTRATO.md §2.8). */
public class InvalidPhoneException extends RuntimeException {

    public InvalidPhoneException() {
        super("Invalid phone number");
    }
}
