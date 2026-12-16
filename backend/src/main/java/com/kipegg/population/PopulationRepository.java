package com.kipegg.population;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence operations for {@code lot} population updates and {@code population_event} logs. */
@Repository
public class PopulationRepository {

  private final JdbcTemplate jdbcTemplate;

  public PopulationRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /** Lightweight projection of {@code lot} fields required for population rules. */
  public record LotSnapshot(
      UUID id,
      UUID farmId,
      LocalDate entryDate,
      int currentBirds,
      String status,
      Instant closedAt) {

    public boolean isClosed() {
      return "CLOSED".equals(status);
    }
  }

  /** Keyset cursor for deterministic descending pagination of population events. */
  public record EventCursor(LocalDate eventDate, Instant createdAt, UUID id) {}

  public Optional<String> findFarmTimezone(UUID farmId) {
    List<String> rows = jdbcTemplate.query(
        "SELECT timezone FROM farm WHERE id = ?",
        (rs, rowNum) -> rs.getString("timezone"),
        farmId);
    return rows.stream().findFirst();
  }

  public Optional<LotSnapshot> findLot(UUID farmId, UUID lotId) {
    List<LotSnapshot> rows = jdbcTemplate.query(
        "SELECT id, farm_id, entry_date, current_birds, status, closed_at "
            + "FROM lot WHERE farm_id = ? AND id = ?",
        (rs, rowNum) -> mapLot(rs),
        farmId,
        lotId);
    return rows.stream().findFirst();
  }

  /**
   * Locks the requested lots with {@code FOR UPDATE} in ascending UUID string order to avoid
   * deadlocks under concurrent transfers.
   */
  public Map<UUID, LotSnapshot> lockLotsInUuidOrder(UUID farmId, List<UUID> lotIds) {
    List<UUID> sortedIds = lotIds.stream()
        .distinct()
        .sorted(Comparator.comparing(UUID::toString))
        .toList();

    Map<UUID, LotSnapshot> locked = new LinkedHashMap<>();
    for (UUID lotId : sortedIds) {
      List<LotSnapshot> rows = jdbcTemplate.query(
          "SELECT id, farm_id, entry_date, current_birds, status, closed_at "
              + "FROM lot WHERE farm_id = ? AND id = ? FOR UPDATE",
          (rs, rowNum) -> mapLot(rs),
          farmId,
          lotId);
      if (!rows.isEmpty()) {
        locked.put(lotId, rows.getFirst());
      }
    }
    return locked;
  }

  public void updateCurrentBirds(UUID farmId, UUID lotId, int newCurrentBirds) {
    jdbcTemplate.update(
        "UPDATE lot SET current_birds = ? WHERE farm_id = ? AND id = ?",
        newCurrentBirds,
        farmId,
        lotId);
  }

  public PopulationEventResponse insertEvent(
      UUID lotId,
      LocalDate eventDate,
      PopulationEventType eventType,
      int quantity,
      String reason,
      UUID createdBy,
      UUID dailyRecordId,
      UUID transferId) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO population_event "
            + "(lot_id, event_date, event_type, quantity, reason, created_by, daily_record_id, transfer_id) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) "
            + "RETURNING id, lot_id, event_date, event_type, quantity, reason, created_by, "
            + "daily_record_id, transfer_id, created_at",
        (rs, rowNum) -> mapEvent(rs),
        lotId,
        Date.valueOf(eventDate),
        eventType.name(),
        quantity,
        reason,
        createdBy,
        dailyRecordId,
        transferId);
  }

  public List<PopulationEventResponse> findEventsByLot(
      UUID farmId,
      UUID lotId,
      EventCursor cursor,
      int limitPlusOne) {
    if (cursor == null) {
      return jdbcTemplate.query(
          "SELECT pe.id, pe.lot_id, pe.event_date, pe.event_type, pe.quantity, pe.reason, "
              + "pe.created_by, pe.daily_record_id, pe.transfer_id, pe.created_at "
              + "FROM population_event pe "
              + "JOIN lot l ON l.id = pe.lot_id "
              + "WHERE l.farm_id = ? AND pe.lot_id = ? "
              + "ORDER BY pe.event_date DESC, pe.created_at DESC, pe.id DESC "
              + "LIMIT ?",
          (rs, rowNum) -> mapEvent(rs),
          farmId,
          lotId,
          limitPlusOne);
    }

    return jdbcTemplate.query(
        "SELECT pe.id, pe.lot_id, pe.event_date, pe.event_type, pe.quantity, pe.reason, "
            + "pe.created_by, pe.daily_record_id, pe.transfer_id, pe.created_at "
            + "FROM population_event pe "
            + "JOIN lot l ON l.id = pe.lot_id "
            + "WHERE l.farm_id = ? AND pe.lot_id = ? "
            + "AND (pe.event_date, pe.created_at, pe.id) < (?, ?, ?) "
            + "ORDER BY pe.event_date DESC, pe.created_at DESC, pe.id DESC "
            + "LIMIT ?",
        (rs, rowNum) -> mapEvent(rs),
        farmId,
        lotId,
        Date.valueOf(cursor.eventDate()),
        Timestamp.from(cursor.createdAt()),
        cursor.id(),
        limitPlusOne);
  }

  private static LotSnapshot mapLot(ResultSet rs) throws SQLException {
    Timestamp closedTs = rs.getTimestamp("closed_at");
    return new LotSnapshot(
        rs.getObject("id", UUID.class),
        rs.getObject("farm_id", UUID.class),
        rs.getDate("entry_date").toLocalDate(),
        rs.getInt("current_birds"),
        rs.getString("status"),
        closedTs == null ? null : closedTs.toInstant());
  }

  private static PopulationEventResponse mapEvent(ResultSet rs) throws SQLException {
    return new PopulationEventResponse(
        rs.getObject("id", UUID.class),
        rs.getObject("lot_id", UUID.class),
        rs.getDate("event_date").toLocalDate(),
        PopulationEventType.valueOf(rs.getString("event_type")),
        rs.getInt("quantity"),
        rs.getString("reason"),
        rs.getObject("created_by", UUID.class),
        rs.getObject("daily_record_id", UUID.class),
        rs.getObject("transfer_id", UUID.class),
        rs.getTimestamp("created_at").toInstant());
  }
}
