package com.MyAnimaLog.Veterinary.infrastructure.clients;

import com.MyAnimaLog.Veterinary.application.shared.ports.out.PetsServicePort;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.AlreadyClaimedException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.InvalidPhoneException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.InvalidWalkInPetException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.OwnerContactRequiredException;
import com.MyAnimaLog.Veterinary.domain.patients.exceptions.PatientNotFoundException;
import com.MyAnimaLog.Veterinary.domain.shared.exceptions.ExternalServiceUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@link PetsServicePort} sobre la API interna de Pets, con {@code X-Internal-Api-Key} y timeout de
 * 3 s (CONTRATOS_COMPARTIDOS.md §2). Mismo patrón que {@link UserServiceRestAdapter}.
 *
 * <p>Cualquier fallo se traduce a {@code ExternalServiceUnavailableException} (503) y
 * <strong>nunca</strong> a un resultado vacío o a {@code false}: estas respuestas deciden si una
 * clínica puede ver la historia clínica de una mascota, así que un Pets caído tiene que cortar la
 * operación, no convertirse en un "no es tu mascota" (que daría un 403 engañoso) ni en un
 * "sí, adelante".
 *
 * <p>Las operaciones de walk-in (WALKIN_CONTRATO.md §4.1/§4.2) sí distinguen el código de error que
 * Pets reporta en un 4xx ({@code code} en el cuerpo) de una falla real del servicio: solo los
 * códigos documentados en el contrato se traducen a la excepción de dominio correspondiente,
 * cualquier otra cosa (red, 5xx, un código que no se reconoce) cae a
 * {@code ExternalServiceUnavailableException} — nunca se asume "validación" por default.
 */
@Component
public class PetsServiceRestAdapter implements PetsServicePort {

    private static final Logger log = LoggerFactory.getLogger(PetsServiceRestAdapter.class);
    private static final String HEADER = "X-Internal-Api-Key";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public PetsServiceRestAdapter(@Value("${app.pets-service.base-url}") String baseUrl,
                                   @Value("${app.security.internal-api-key}") String internalApiKey,
                                   ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HEADER, internalApiKey)
                .requestFactory(requestFactory())
                .build();
    }

    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3_000);
        factory.setReadTimeout(3_000);
        return factory;
    }

    @Override
    public boolean isOwner(UUID petId, UUID userId) {
        try {
            OwnerResponse response = restClient.get()
                    .uri("/internal/pets/{petId}/owner/{userId}", petId, userId)
                    .retrieve()
                    .body(OwnerResponse.class);
            if (response == null || response.isOwner() == null) {
                throw new ExternalServiceUnavailableException("Pets service returned an empty body");
            }
            return response.isOwner();
        } catch (RestClientException ex) {
            // Sin el petId/userId en el log no hay forma de investigar un 503 reportado por un
            // usuario; no son datos sensibles (son identificadores opacos).
            log.error("Pets service ownership check failed for petId={} userId={}", petId, userId, ex);
            throw new ExternalServiceUnavailableException("Pets service lookup failed", ex);
        }
    }

    @Override
    public Map<UUID, PetInfo> getPets(List<UUID> petIds) {
        if (petIds == null || petIds.isEmpty()) {
            // Sin ids no hay nada que preguntar: evita una llamada HTTP que Pets respondería vacía.
            return Map.of();
        }
        List<UUID> ids = petIds.stream().distinct().toList();
        try {
            PetInfo[] response = restClient.post()
                    .uri("/internal/pets/batch")
                    .body(new BatchRequest(ids))
                    .retrieve()
                    .body(PetInfo[].class);
            if (response == null) {
                throw new ExternalServiceUnavailableException("Pets service returned an empty body");
            }
            Map<UUID, PetInfo> byId = new LinkedHashMap<>();
            for (PetInfo pet : response) {
                if (pet != null && pet.id() != null) {
                    byId.put(pet.id(), pet);
                }
            }
            return byId;
        } catch (RestClientException ex) {
            log.error("Pets service batch lookup failed for {} ids", ids.size(), ex);
            throw new ExternalServiceUnavailableException("Pets service lookup failed", ex);
        }
    }

    @Override
    public WalkInPetResult createWalkInPet(UUID veterinaryId, WalkInPetRequest pet, OwnerContact owner) {
        try {
            WalkInResponseBody response = restClient.post()
                    .uri("/internal/pets/walk-in")
                    .body(new WalkInRequestBody(veterinaryId, pet, owner))
                    .retrieve()
                    .body(WalkInResponseBody.class);
            if (response == null || response.petId() == null) {
                throw new ExternalServiceUnavailableException("Pets service returned an empty body");
            }
            return new WalkInPetResult(response.petId(), response.claimStatus(), response.ownerContact());
        } catch (HttpClientErrorException ex) {
            throw mapWalkInError(ex, veterinaryId);
        } catch (RestClientException ex) {
            log.error("Pets walk-in pet creation failed for veterinaryId={}", veterinaryId, ex);
            throw new ExternalServiceUnavailableException("Pets walk-in pet creation failed", ex);
        }
    }

    @Override
    public ClaimInvitationResult generateClaimInvitation(UUID petId, UUID veterinaryId) {
        try {
            ClaimInvitationResponseBody response = restClient.post()
                    .uri("/internal/pets/{petId}/claim-invitation", petId)
                    .body(new ClaimInvitationRequestBody(veterinaryId))
                    .retrieve()
                    .body(ClaimInvitationResponseBody.class);
            if (response == null || response.token() == null) {
                throw new ExternalServiceUnavailableException("Pets service returned an empty body");
            }
            return new ClaimInvitationResult(response.token(), response.expiresAt(), response.claimStatus());
        } catch (HttpClientErrorException ex) {
            throw mapClaimInvitationError(ex, petId);
        } catch (RestClientException ex) {
            log.error("Pets claim-invitation call failed for petId={}", petId, ex);
            throw new ExternalServiceUnavailableException("Pets claim-invitation call failed", ex);
        }
    }

    private RuntimeException mapWalkInError(HttpClientErrorException ex, UUID veterinaryId) {
        String code = extractCode(ex);
        if ("INVALID_PHONE".equals(code)) {
            return new InvalidPhoneException();
        }
        if ("OWNER_CONTACT_REQUIRED".equals(code)) {
            return new OwnerContactRequiredException();
        }
        if ("VALIDATION_ERROR".equals(code)) {
            return new InvalidWalkInPetException();
        }
        log.error("Pets walk-in pet creation rejected for veterinaryId={} with code={}", veterinaryId, code);
        return new ExternalServiceUnavailableException("Pets walk-in pet creation failed");
    }

    private RuntimeException mapClaimInvitationError(HttpClientErrorException ex, UUID petId) {
        String code = extractCode(ex);
        if ("PET_NOT_FOUND".equals(code)) {
            return new PatientNotFoundException();
        }
        if ("ALREADY_CLAIMED".equals(code)) {
            return new AlreadyClaimedException();
        }
        log.error("Pets claim-invitation call rejected for petId={} with code={}", petId, code);
        return new ExternalServiceUnavailableException("Pets claim-invitation call failed");
    }

    /** {@code null} si el cuerpo no es JSON o no trae {@code code} — nunca lanza por esto. */
    private String extractCode(HttpClientErrorException ex) {
        try {
            JsonNode node = objectMapper.readTree(ex.getResponseBodyAsString());
            JsonNode codeNode = node.path("code");
            return codeNode.isMissingNode() ? null : codeNode.asText(null);
        } catch (Exception parseEx) {
            return null;
        }
    }

    private record BatchRequest(List<UUID> ids) {
    }

    /** {@code Boolean} y no {@code boolean}: así un cuerpo sin el campo no se lee como {@code false}. */
    private record OwnerResponse(Boolean isOwner) {
    }

    private record WalkInRequestBody(UUID veterinaryId, WalkInPetRequest pet, OwnerContact owner) {
    }

    private record WalkInResponseBody(UUID petId, String claimStatus, OwnerContact ownerContact) {
    }

    private record ClaimInvitationRequestBody(UUID veterinaryId) {
    }

    private record ClaimInvitationResponseBody(String token, OffsetDateTime expiresAt, String claimStatus) {
    }
}
