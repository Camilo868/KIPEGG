package com.kipegg.audit;

import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;

/**
 * Shared port for writing sanitized operational audit entries into {@code audit_event}
 * within the caller's active database transaction and {@code traceId} context.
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
