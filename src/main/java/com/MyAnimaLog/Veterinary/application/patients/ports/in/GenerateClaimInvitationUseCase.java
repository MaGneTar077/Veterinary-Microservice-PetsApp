package com.MyAnimaLog.Veterinary.application.patients.ports.in;

import com.MyAnimaLog.Veterinary.application.patients.dto.GenerateClaimInvitationResponse;

import java.util.UUID;

public interface GenerateClaimInvitationUseCase {
    GenerateClaimInvitationResponse generate(UUID veterinaryId, UUID petId);
}
