package com.MyAnimaLog.Veterinary.domain.patients.exceptions;

/** La mascota walk-in ya fue reclamada por un dueño (WALKIN_CONTRATO.md §4.2). */
public class AlreadyClaimedException extends RuntimeException {

    public AlreadyClaimedException() {
        super("This pet has already been claimed");
    }
}
