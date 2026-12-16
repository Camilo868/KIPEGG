package com.kipegg.population;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.web.TraceContext;
import com.kipegg.security.AuthenticatedUser;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** JDBC implementation writing population audit records inside the active transaction. */
@Component
public class JdbcPopulationAuditRecorder implements PopulationAuditRecorder {

  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;

  public JdbcPopulationAuditRecorder(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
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
    String detailJson = serializeDetail(detail);
    jdbcTemplate.update(
        "INSERT INTO audit_event "
            + "(farm_id, actor_user_id, actor_username, action, entity_type, entity_id, trace_id, detail) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)",
        farmId,
        actor.userId(),
        actor.username(),
        action,
        entityType,
        entityId,
        TraceContext.currentTraceId(),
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
}
