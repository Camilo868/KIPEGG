package com.kipegg.observability;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

public record AgentTraceEvent(
    String traceId,
    String sessionId,
    String agentName,
    String eventType,
    Instant occurredAt,
    String status,
    Long durationMs,
    Map<String, Object> attributes) {

  public AgentTraceEvent {
    Objects.requireNonNull(traceId, "traceId is required");
    Objects.requireNonNull(eventType, "eventType is required");
    occurredAt = occurredAt == null ? Instant.now() : occurredAt;
    attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
  }
}

