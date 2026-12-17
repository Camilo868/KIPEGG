package com.kipegg.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC repository for querying farm audit events ordered newest-first. */
@Repository
public class AuditRepository {

  private static final TypeReference<Map<String, Object>> DETAIL_MAP_TYPE = new TypeReference<>() {};
  private static final String SELECT_COLUMNS =
      "SELECT id, actor_user_id, actor_username, action, entity_type, entity_id, "
          + "trace_id, created_at, detail::text AS detail_json "
          + "FROM audit_event ";

  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;

  public AuditRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.objectMapper = objectMapper;
  }

  public record AuditCursor(Instant createdAt, UUID id) {}

  public Optional<String> findFarmTimezone(UUID farmId) {
    List<String> rows = jdbcTemplate.query(
        "SELECT timezone FROM farm WHERE id = ?",
        (rs, rowNum) -> rs.getString("timezone"),
        farmId);
    return rows.stream().findFirst();
  }

  public List<AuditEventResponse> findEvents(
      UUID farmId,
      Instant fromInclusive,
      Instant toExclusive,
      AuditCursor cursor,
      int limitPlusOne) {
    Timestamp fromTs = Timestamp.from(fromInclusive);
    Timestamp toTs = Timestamp.from(toExclusive);

    if (cursor == null) {
      return jdbcTemplate.query(
          SELECT_COLUMNS
              + "WHERE farm_id = ? AND created_at >= ? AND created_at < ? "
              + "ORDER BY created_at DESC, id DESC "
              + "LIMIT ?",
          (rs, rowNum) -> mapEvent(rs),
          farmId,
          fromTs,
          toTs,
          limitPlusOne);
    }

    return jdbcTemplate.query(
        SELECT_COLUMNS
            + "WHERE farm_id = ? AND created_at >= ? AND created_at < ? "
            + "AND (created_at, id) < (?, ?) "
            + "ORDER BY created_at DESC, id DESC "
            + "LIMIT ?",
        (rs, rowNum) -> mapEvent(rs),
        farmId,
        fromTs,
        toTs,
        Timestamp.from(cursor.createdAt()),
        cursor.id(),
        limitPlusOne);
  }

  private AuditEventResponse mapEvent(ResultSet rs) throws SQLException {
    String detailJson = rs.getString("detail_json");
    return new AuditEventResponse(
        rs.getObject("id", UUID.class),
        rs.getObject("actor_user_id", UUID.class),
        rs.getString("actor_username"),
        rs.getString("action"),
        rs.getString("entity_type"),
        rs.getObject("entity_id", UUID.class),
        rs.getString("trace_id"),
        rs.getTimestamp("created_at").toInstant(),
        deserializeDetail(detailJson));
  }

  private Map<String, Object> deserializeDetail(String detailJson) {
    if (detailJson == null) {
      return null;
    }
    try {
      return objectMapper.readValue(detailJson, DETAIL_MAP_TYPE);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Failed to deserialize audit_event detail", ex);
    }
  }
}
