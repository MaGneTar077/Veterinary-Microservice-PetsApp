package com.MyAnimaLog.Veterinary.application.patients.ports.in;

import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientResponse;

import java.util.UUID;

public interface WalkInPatientUseCase {
    WalkInPatientResponse register(UUID veterinaryId, WalkInPatientRequest request);
}
