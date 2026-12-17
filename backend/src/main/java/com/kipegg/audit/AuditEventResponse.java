package com.kipegg.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** API representation of an {@code audit_event} row matching OpenAPI {@code AuditEvent}. */
public record AuditEventResponse(
    UUID id,
    UUID actorUserId,
    String actorUsername,
    String action,
    String entityType,
    UUID entityId,
    String traceId,
    Instant createdAt,
    Map<String, Object> detail) {}
