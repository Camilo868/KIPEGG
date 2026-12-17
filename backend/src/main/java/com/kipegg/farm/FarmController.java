package com.kipegg.farm;

import com.kipegg.api.common.CursorPage;
import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for configuring farms and managing farm memberships ({@code US-02}). */
@RestController
public class FarmController {

  private final FarmService service;

  public FarmController(FarmService service) {
    this.service = service;
  }

  @PostMapping("/api/v1/farms")
  public ResponseEntity<FarmResponse> create(
      @RequestBody Map<String, Object> body,
      Authentication authentication) {
    FarmResponse created = service.create(
        AuthenticatedUser.fromAuthentication(authentication), body);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @GetMapping("/api/v1/farms/{farmId}")
  public FarmResponse get(
      @PathVariable UUID farmId,
      Authentication authentication) {
    return service.get(farmId, AuthenticatedUser.fromAuthentication(authentication));
  }

  @PatchMapping("/api/v1/farms/{farmId}")
  public FarmResponse update(
      @PathVariable UUID farmId,
      @RequestBody Map<String, Object> body,
      Authentication authentication) {
    return service.update(farmId, AuthenticatedUser.fromAuthentication(authentication), body);
  }

  @GetMapping("/api/v1/farms/{farmId}/members")
  public CursorPage<MemberResponse> listMembers(
      @PathVariable UUID farmId,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit,
      Authentication authentication) {
    return service.listMembers(
        farmId, AuthenticatedUser.fromAuthentication(authentication), cursor, limit);
  }

  @PutMapping("/api/v1/farms/{farmId}/members/{userId}")
  public MemberResponse setMember(
      @PathVariable UUID farmId,
      @PathVariable UUID userId,
      @RequestBody Map<String, Object> body,
      Authentication authentication) {
    return service.setMember(
        farmId, userId, AuthenticatedUser.fromAuthentication(authentication), body);
  }
}
