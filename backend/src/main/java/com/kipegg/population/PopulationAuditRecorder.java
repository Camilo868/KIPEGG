package com.kipegg.population;

import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;

/**
 * Decoupled port for writing population audit entries into {@code audit_event}.
 * Facilitates later integration with the shared {@code US-17} audit module.
 */
public interface PopulationAuditRecorder {

  void record(
      UUID farmId,
      AuthenticatedUser actor,
      String action,
      String entityType,
      UUID entityId,
      Map<String, Object> detail);
}
