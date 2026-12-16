package com.kipegg.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DashboardRepository {
  record Farm(String timezone, String currency) {}
  record Lot(UUID id, LocalDate entry, int initial, int current, boolean closed, Instant closedAt) {}
  record Day(UUID lotId, LocalDate date, int eggs, int cracked, BigDecimal feed) {}
  record Movement(UUID lotId, LocalDate date, long delta, long deaths) {}
  record Finance(BigDecimal revenue, BigDecimal expenses, BigDecimal feedCost, boolean generalExpenses) {}

  private final NamedParameterJdbcTemplate jdbc;

  public DashboardRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  Farm findFarm(UUID farmId) {
    return jdbc.queryForObject("SELECT timezone, currency FROM farm WHERE id = :farm",
        new MapSqlParameterSource("farm", farmId),
        (rs, row) -> new Farm(rs.getString("timezone"), rs.getString("currency")));
  }

  List<Lot> findLots(UUID farmId, UUID lotId) {
    return jdbc.query("""
        SELECT id, entry_date, initial_birds, current_birds, status, closed_at
        FROM lot WHERE farm_id = :farm AND (CAST(:lot AS uuid) IS NULL OR id = :lot)
        """, scope(farmId, lotId), (rs, row) -> {
          OffsetDateTime closing = rs.getObject("closed_at", OffsetDateTime.class);
          return new Lot(rs.getObject("id", UUID.class), rs.getObject("entry_date", LocalDate.class),
              rs.getInt("initial_birds"), rs.getInt("current_birds"), "CLOSED".equals(rs.getString("status")),
              closing == null ? null : closing.toInstant());
        });
  }

  List<Day> findDays(UUID farmId, UUID lotId, LocalDate from, LocalDate to) {
    return jdbc.query("""
        SELECT d.lot_id, d.record_date, d.eggs_total, d.cracked_eggs, d.feed_kg
        FROM daily_record d JOIN lot l ON l.id = d.lot_id
        WHERE l.farm_id = :farm AND (CAST(:lot AS uuid) IS NULL OR l.id = :lot)
          AND d.record_date BETWEEN :from AND :to
        """, period(farmId, lotId, from, to), (rs, row) ->
        new Day(rs.getObject("lot_id", UUID.class), rs.getObject("record_date", LocalDate.class),
            rs.getInt("eggs_total"), rs.getInt("cracked_eggs"), rs.getBigDecimal("feed_kg")));
  }

  List<Movement> findMovements(UUID farmId, UUID lotId) {
    return jdbc.query("""
        SELECT p.lot_id, p.event_date,
          SUM(CASE WHEN p.event_type IN ('ADDITION', 'TRANSFER_IN')
                   THEN p.quantity ELSE -p.quantity END) AS delta,
          SUM(CASE WHEN p.event_type = 'MORTALITY' THEN p.quantity ELSE 0 END) AS deaths
        FROM population_event p JOIN lot l ON l.id = p.lot_id
        WHERE l.farm_id = :farm AND (CAST(:lot AS uuid) IS NULL OR l.id = :lot)
        GROUP BY p.lot_id, p.event_date
        ORDER BY p.lot_id, p.event_date
        """, scope(farmId, lotId), (rs, row) ->
        new Movement(rs.getObject("lot_id", UUID.class), rs.getObject("event_date", LocalDate.class),
            rs.getLong("delta"), rs.getLong("deaths")));
  }

  List<UUID> findUnlinkedMortality(UUID farmId, UUID lotId, LocalDate to) {
    return jdbc.query("""
        SELECT DISTINCT d.lot_id
        FROM daily_record d JOIN lot l ON l.id = d.lot_id
        LEFT JOIN population_event p ON p.daily_record_id = d.id
        WHERE l.farm_id = :farm AND (CAST(:lot AS uuid) IS NULL OR l.id = :lot)
          AND d.record_date <= :to AND d.mortality <> COALESCE(p.quantity, 0)
        """, scope(farmId, lotId).addValue("to", to),
        (rs, row) -> rs.getObject("lot_id", UUID.class));
  }

  Finance findFinance(UUID farmId, UUID lotId, LocalDate from, LocalDate to) {
    var params = period(farmId, lotId, from, to);
    BigDecimal revenue = jdbc.queryForObject(lotId == null ? """
        SELECT COALESCE(SUM(s.total_amount), 0) FROM sale s
        WHERE s.farm_id = :farm AND s.status = 'CONFIRMED' AND s.sale_date BETWEEN :from AND :to
        """ : """
        SELECT COALESCE(SUM(a.quantity * i.unit_price), 0)
        FROM sale s JOIN sale_item i ON i.sale_id = s.id
        JOIN sale_allocation a ON a.sale_item_id = i.id AND a.farm_id = s.farm_id
        WHERE s.farm_id = :farm AND s.status = 'CONFIRMED' AND s.sale_date BETWEEN :from AND :to
          AND a.lot_id = :lot
          AND i.units = (SELECT SUM(other.quantity) FROM sale_allocation other WHERE other.sale_item_id = i.id)
        """, params, BigDecimal.class);
    return jdbc.queryForObject("""
        SELECT
          COALESCE(SUM(amount) FILTER (WHERE CAST(:lot AS uuid) IS NULL OR lot_id = :lot), 0) AS total,
          COALESCE(SUM(amount) FILTER (WHERE category = 'FEED'
            AND (CAST(:lot AS uuid) IS NULL OR lot_id = :lot)), 0) AS feed_cost,
          COUNT(*) FILTER (WHERE lot_id IS NULL) > 0 AS general_expenses
        FROM expense WHERE farm_id = :farm AND voided_at IS NULL AND expense_date BETWEEN :from AND :to
        """, params, (rs, row) ->
        new Finance(revenue, rs.getBigDecimal("total"), rs.getBigDecimal("feed_cost"),
            rs.getBoolean("general_expenses")));
  }

  private MapSqlParameterSource scope(UUID farmId, UUID lotId) {
    return new MapSqlParameterSource("farm", farmId).addValue("lot", lotId);
  }

  private MapSqlParameterSource period(UUID farmId, UUID lotId, LocalDate from, LocalDate to) {
    return scope(farmId, lotId).addValue("from", from).addValue("to", to);
  }
}
