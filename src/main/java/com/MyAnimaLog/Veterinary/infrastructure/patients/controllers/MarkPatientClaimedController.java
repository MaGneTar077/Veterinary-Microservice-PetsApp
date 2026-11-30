package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.ClaimedPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.MarkPatientClaimedUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/veterinaries")
@RequiredArgsConstructor
public class MarkPatientClaimedController {

    private final MarkPatientClaimedUseCase markPatientClaimedUseCase;

    @PostMapping("/{veterinaryId}/patients/{petId}/claimed")
    public ResponseEntity<Void> markClaimed(
            @PathVariable UUID veterinaryId,
            @PathVariable UUID petId,
            @RequestBody ClaimedPatientRequest request) {
        markPatientClaimedUseCase.markClaimed(veterinaryId, petId, request);
        return ResponseEntity.noContent().build();
    }
}
