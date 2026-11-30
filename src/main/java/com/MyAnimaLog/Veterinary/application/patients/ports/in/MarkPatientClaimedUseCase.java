package com.MyAnimaLog.Veterinary.application.patients.ports.in;

import com.MyAnimaLog.Veterinary.application.patients.dto.ClaimedPatientRequest;

import java.util.UUID;

public interface MarkPatientClaimedUseCase {
    void markClaimed(UUID veterinaryId, UUID petId, ClaimedPatientRequest request);
}
