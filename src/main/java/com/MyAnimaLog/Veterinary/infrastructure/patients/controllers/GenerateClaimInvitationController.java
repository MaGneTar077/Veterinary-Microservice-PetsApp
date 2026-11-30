package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.GenerateClaimInvitationResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.GenerateClaimInvitationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/veterinary")
@RequiredArgsConstructor
public class GenerateClaimInvitationController {

    private final GenerateClaimInvitationUseCase generateClaimInvitationUseCase;

    @PostMapping("/{veterinaryId}/patients/{petId}/claim-invitation")
    public ResponseEntity<GenerateClaimInvitationResponse> generate(
            @PathVariable UUID veterinaryId,
            @PathVariable UUID petId) {
        return ResponseEntity.ok(generateClaimInvitationUseCase.generate(veterinaryId, petId));
    }
}
