package com.kipegg.production;

import com.kipegg.api.error.ApiException;
import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DailyRecordController {
  private final DailyRecordService service;

  public DailyRecordController(DailyRecordService service) {
    this.service = service;
  }

  @PostMapping("/api/v1/farms/{farmId}/lots/{lotId}/daily-records")
  public ResponseEntity<DailyRecordResponse> create(
      @PathVariable UUID farmId,
      @PathVariable UUID lotId,
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Map<String, Object> body,
      Authentication authentication) {
    return service.create(farmId, lotId, AuthenticatedUser.fromAuthentication(authentication), parseKey(key), body)
        .toResponseEntity();
  }

  private UUID parseKey(String value) {
    try {
      UUID key = UUID.fromString(value);
      if (key.toString().equalsIgnoreCase(value)) {
        return key;
      }
    } catch (IllegalArgumentException ignored) {
      // UUID.fromString also accepts shortened forms outside the API contract.
    }
    throw ApiException.badRequest("Idempotency-Key debe ser un UUID válido.");
  }
}
