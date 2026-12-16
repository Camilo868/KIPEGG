package com.kipegg.population;

import com.kipegg.api.common.CursorPage;
import com.kipegg.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST controller for population adjustments, transfers, and movement history ({@code US-04}). */
@RestController
@RequestMapping("/api/v1/farms/{farmId}")
public class PopulationController {

  private final PopulationService populationService;

  public PopulationController(PopulationService populationService) {
    this.populationService = populationService;
  }

  @GetMapping("/lots/{lotId}/population-events")
  public CursorPage<PopulationEventResponse> listPopulationEvents(
      @PathVariable UUID farmId,
      @PathVariable UUID lotId,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return populationService.listEvents(farmId, lotId, user, cursor, limit);
  }

  @PostMapping("/lots/{lotId}/population-events")
  public ResponseEntity<PopulationEventResponse> recordPopulationEvent(
      @PathVariable UUID farmId,
      @PathVariable UUID lotId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody AdjustmentInput input,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    PopulationEventResponse created = populationService.recordAdjustment(
        farmId, lotId, user, idempotencyKey, input);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @PostMapping("/population-transfers")
  public ResponseEntity<PopulationTransferResponse> transferPopulation(
      @PathVariable UUID farmId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody TransferInput input,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    PopulationTransferResponse created = populationService.transferPopulation(
        farmId, user, idempotencyKey, input);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }
}
