package com.kipegg.inventory;

import com.kipegg.api.common.EggGrade;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read queries for reconciling egg production against confirmed sale allocations. */
@Repository
public class InventoryRepository {

  private final JdbcTemplate jdbcTemplate;

  public InventoryRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /** Raw aggregated inventory row before domain validation and sorting. */
  public record InventoryAggregateRow(
      UUID lotId,
      EggGrade grade,
      long produced,
      long sold,
      long available) {}

  public boolean lotExistsInFarm(UUID farmId, UUID lotId) {
    Boolean exists = jdbcTemplate.queryForObject(
        "SELECT EXISTS (SELECT 1 FROM lot WHERE farm_id = ? AND id = ?)",
        Boolean.class,
        farmId,
        lotId);
    return Boolean.TRUE.equals(exists);
  }

  /**
   * Checks whether any confirmed sale item up to {@code asOf} lacks complete lot allocations
   * ({@code LEGACY_UNALLOCATED}), optionally narrowed to a single grade.
   */
  public boolean hasUnallocatedConfirmedSales(UUID farmId, LocalDate asOf, EggGrade grade) {
    StringBuilder sql = new StringBuilder(
        "SELECT EXISTS ("
            + "SELECT 1 "
            + "FROM sale s "
            + "JOIN sale_item si ON si.sale_id = s.id "
            + "LEFT JOIN sale_allocation sa ON sa.sale_item_id = si.id AND sa.farm_id = s.farm_id "
            + "WHERE s.farm_id = ? "
            + "AND s.status = 'CONFIRMED' "
            + "AND s.sale_date <= ? ");
    List<Object> params = new ArrayList<>();
    params.add(farmId);
    params.add(Date.valueOf(asOf));

    if (grade != null) {
      sql.append("AND si.grade = ? ");
      params.add(grade.name());
    }

    sql.append("GROUP BY si.id, si.units HAVING COALESCE(SUM(sa.quantity), 0) <> si.units)");
    Boolean exists = jdbcTemplate.queryForObject(sql.toString(), Boolean.class, params.toArray());
    return Boolean.TRUE.equals(exists);
  }

  /**
   * Aggregates produced and sold egg quantities per {@code (lot_id, grade)}.
   * {@code available} is always cumulative up to {@code asOf}, while {@code produced} and
   * {@code sold} reflect {@code [from, asOf]} when {@code from} is provided.
   */
  public List<InventoryAggregateRow> findInventory(
      UUID farmId,
      LocalDate asOf,
      LocalDate from,
      UUID lotId,
      EggGrade grade) {
    List<Object> params = new ArrayList<>();
    String producedFilter = (from == null) ? "TRUE" : "dr.record_date >= ?";
    String soldFilter = (from == null) ? "TRUE" : "s.sale_date >= ?";

    StringBuilder sql = new StringBuilder("WITH produced_agg AS (");
    sql.append("SELECT dr.lot_id, eg.grade, ");
    sql.append("COALESCE(SUM(CASE WHEN ").append(producedFilter).append(" THEN eg.quantity ELSE 0 END), 0)::bigint AS produced_period, ");
    sql.append("COALESCE(SUM(eg.quantity), 0)::bigint AS produced_cum ");
    sql.append("FROM daily_record dr ");
    sql.append("JOIN lot l ON l.id = dr.lot_id ");
    sql.append("JOIN egg_grade eg ON eg.daily_record_id = dr.id ");
    sql.append("WHERE l.farm_id = ? AND dr.record_date <= ? ");

    if (from != null) {
      params.add(Date.valueOf(from));
    }
    params.add(farmId);
    params.add(Date.valueOf(asOf));
    if (lotId != null) {
      sql.append("AND dr.lot_id = ? ");
      params.add(lotId);
    }
    if (grade != null) {
      sql.append("AND eg.grade = ? ");
      params.add(grade.name());
    }
    sql.append("GROUP BY dr.lot_id, eg.grade), ");

    sql.append("sold_agg AS (");
    sql.append("SELECT sa.lot_id, si.grade, ");
    sql.append("COALESCE(SUM(CASE WHEN ").append(soldFilter).append(" THEN sa.quantity ELSE 0 END), 0)::bigint AS sold_period, ");
    sql.append("COALESCE(SUM(sa.quantity), 0)::bigint AS sold_cum ");
    sql.append("FROM sale s ");
    sql.append("JOIN sale_item si ON si.sale_id = s.id ");
    sql.append("JOIN sale_allocation sa ON sa.sale_item_id = si.id AND sa.farm_id = s.farm_id ");
    sql.append("WHERE s.farm_id = ? AND s.status = 'CONFIRMED' AND s.sale_date <= ? ");

    if (from != null) {
      params.add(Date.valueOf(from));
    }
    params.add(farmId);
    params.add(Date.valueOf(asOf));
    if (lotId != null) {
      sql.append("AND sa.lot_id = ? ");
      params.add(lotId);
    }
    if (grade != null) {
      sql.append("AND si.grade = ? ");
      params.add(grade.name());
    }
    sql.append("GROUP BY sa.lot_id, si.grade) ");

    sql.append("SELECT COALESCE(p.lot_id, s.lot_id) AS lot_id, ");
    sql.append("COALESCE(p.grade, s.grade) AS grade, ");
    sql.append("COALESCE(p.produced_period, 0) AS produced, ");
    sql.append("COALESCE(s.sold_period, 0) AS sold, ");
    sql.append("(COALESCE(p.produced_cum, 0) - COALESCE(s.sold_cum, 0)) AS available ");
    sql.append("FROM produced_agg p ");
    sql.append("FULL OUTER JOIN sold_agg s ON s.lot_id = p.lot_id AND s.grade = p.grade ");
    sql.append("WHERE COALESCE(p.produced_cum, 0) > 0 OR COALESCE(s.sold_cum, 0) > 0");

    return jdbcTemplate.query(
        sql.toString(),
        (rs, rowNum) -> new InventoryAggregateRow(
            rs.getObject("lot_id", UUID.class),
            EggGrade.valueOf(rs.getString("grade")),
            rs.getLong("produced"),
            rs.getLong("sold"),
            rs.getLong("available")),
        params.toArray());
  }

  /** Computes cumulative available stock for a single {@code (lotId, grade)} up to {@code asOf}. */
  public long findAvailableStock(UUID farmId, UUID lotId, EggGrade grade, LocalDate asOf) {
    Long produced = jdbcTemplate.queryForObject(
        "SELECT COALESCE(SUM(eg.quantity), 0)::bigint "
            + "FROM daily_record dr "
            + "JOIN lot l ON l.id = dr.lot_id "
            + "JOIN egg_grade eg ON eg.daily_record_id = dr.id "
            + "WHERE l.farm_id = ? AND dr.lot_id = ? AND eg.grade = ? AND dr.record_date <= ?",
        Long.class,
        farmId,
        lotId,
        grade.name(),
        Date.valueOf(asOf));

    Long sold = jdbcTemplate.queryForObject(
        "SELECT COALESCE(SUM(sa.quantity), 0)::bigint "
            + "FROM sale s "
            + "JOIN sale_item si ON si.sale_id = s.id "
            + "JOIN sale_allocation sa ON sa.sale_item_id = si.id AND sa.farm_id = s.farm_id "
            + "WHERE s.farm_id = ? AND s.status = 'CONFIRMED' AND sa.lot_id = ? "
            + "AND si.grade = ? AND s.sale_date <= ?",
        Long.class,
        farmId,
        lotId,
        grade.name(),
        Date.valueOf(asOf));

    return (produced == null ? 0L : produced) - (sold == null ? 0L : sold);
  }
}
