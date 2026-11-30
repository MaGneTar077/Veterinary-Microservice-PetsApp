package com.MyAnimaLog.Veterinary.infrastructure.patients.controllers;

import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientRequest;
import com.MyAnimaLog.Veterinary.application.patients.dto.WalkInPatientResponse;
import com.MyAnimaLog.Veterinary.application.patients.ports.in.WalkInPatientUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/veterinary")
@RequiredArgsConstructor
public class WalkInPatientController {

    private final WalkInPatientUseCase walkInPatientUseCase;

    @PostMapping("/{veterinaryId}/patients/walk-in")
    public ResponseEntity<WalkInPatientResponse> register(
            @PathVariable UUID veterinaryId,
            @RequestBody WalkInPatientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(walkInPatientUseCase.register(veterinaryId, request));
    }
}
