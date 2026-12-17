package com.kipegg.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.web.TraceContext;
import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** JDBC implementation writing sanitized audit records inside the active transaction. */
@Component
public class JdbcAuditRecorder implements AuditRecorder {

  private static final int MAX_IDENTIFIER_LENGTH = 80;
  private static final int MAX_TRACE_ID_LENGTH = 64;

  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;

  public JdbcAuditRecorder(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.objectMapper = objectMapper;
  }

  @Override
  public void record(
      UUID farmId,
      AuthenticatedUser actor,
      String action,
      String entityType,
      UUID entityId,
      Map<String, Object> detail) {
    Objects.requireNonNull(actor, "actor is required for audit events");
    String actorUsername = normalizeRequired(actor.username(), "actor.username", MAX_IDENTIFIER_LENGTH);
    String normalizedAction = normalizeRequired(action, "action", MAX_IDENTIFIER_LENGTH);
    String normalizedEntityType = normalizeRequired(entityType, "entityType", MAX_IDENTIFIER_LENGTH);
    String traceId = normalizeOptional(TraceContext.currentTraceId(), MAX_TRACE_ID_LENGTH);
    String detailJson = serializeDetail(AuditDetailSanitizer.sanitize(detail));

    jdbcTemplate.update(
        "INSERT INTO audit_event "
            + "(farm_id, actor_user_id, actor_username, action, entity_type, entity_id, trace_id, detail) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)",
        farmId,
        actor.userId(),
        actorUsername,
        normalizedAction,
        normalizedEntityType,
        entityId,
        traceId,
        detailJson);
  }

  private String serializeDetail(Map<String, Object> detail) {
    if (detail == null || detail.isEmpty()) {
      return "{}";
    }
    try {
      return objectMapper.writeValueAsString(detail);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Failed to serialize audit_event detail", ex);
    }
  }

  private static String normalizeRequired(String value, String fieldName, int maxLength) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(fieldName + " must not be blank");
    }
    String trimmed = value.trim();
    return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
  }

  private static String normalizeOptional(String value, int maxLength) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
  }
}
