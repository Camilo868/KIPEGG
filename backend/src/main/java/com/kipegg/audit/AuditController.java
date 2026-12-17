package com.kipegg.audit;

import com.kipegg.api.common.CursorPage;
import com.kipegg.security.AuthenticatedUser;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only REST controller for querying farm audit events ({@code US-17}). */
@RestController
@RequestMapping("/api/v1/farms/{farmId}/audit-events")
public class AuditController {

  private final AuditService auditService;

  public AuditController(AuditService auditService) {
    this.auditService = auditService;
  }

  @GetMapping
  public CursorPage<AuditEventResponse> listEvents(
      @PathVariable UUID farmId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return auditService.listEvents(farmId, user, from, to, cursor, limit);
  }
}
