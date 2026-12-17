package com.kipegg.audit;

import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;

/**
 * Decoupled port for writing operational audit entries into {@code audit_event}.
 * US-17 will consolidate the shared audit module; farm operations already use
 * the same transaction and traceId contract.
 */
public interface AuditRecorder {

  void record(
      UUID farmId,
      AuthenticatedUser actor,
      String action,
      String entityType,
      UUID entityId,
      Map<String, Object> detail);
}
