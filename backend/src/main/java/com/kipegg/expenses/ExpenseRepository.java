package com.kipegg.expenses;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC persistence for farm expenses and their deterministic cursor listing. */
@Repository
public class ExpenseRepository {

  private static final String SELECT_EXPENSE =
      "SELECT e.id, e.farm_id, e.expense_date, e.category, e.lot_id, e.amount, "
          + "e.description, f.currency, e.voided_at, e.created_at "
          + "FROM expense e JOIN farm f ON f.id = e.farm_id ";

  private final JdbcTemplate jdbcTemplate;

  public ExpenseRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public record FarmContext(String timezone, String currency) {}

  public record ExpenseCursor(LocalDate expenseDate, Instant createdAt, UUID id) {}

  public record ExpenseRecord(ExpenseResponse expense, Instant createdAt) {}

  private record ExpenseRow(
      UUID id,
      UUID farmId,
      LocalDate expenseDate,
      ExpenseCategory category,
      UUID lotId,
      BigDecimal amount,
      String description,
      String currency,
      Instant voidedAt,
      Instant createdAt) {

    ExpenseRecord toRecord() {
      ExpenseStatus status = voidedAt == null ? ExpenseStatus.CONFIRMED : ExpenseStatus.VOIDED;
      ExpenseResponse response = new ExpenseResponse(
          id,
          farmId,
          expenseDate,
          category,
          lotId,
          amount.setScale(2).toPlainString(),
          description,
          currency.trim(),
          status,
          voidedAt);
      return new ExpenseRecord(response, createdAt);
    }
  }

  public Optional<FarmContext> findFarmContext(UUID farmId) {
    return jdbcTemplate.query(
            "SELECT timezone, currency FROM farm WHERE id = ?",
            (rs, rowNum) -> new FarmContext(rs.getString("timezone"), rs.getString("currency")),
            farmId)
        .stream()
        .findFirst();
  }

  public boolean lotExistsInFarm(UUID farmId, UUID lotId) {
    Boolean exists = jdbcTemplate.queryForObject(
        "SELECT EXISTS (SELECT 1 FROM lot WHERE farm_id = ? AND id = ?)",
        Boolean.class,
        farmId,
        lotId);
    return Boolean.TRUE.equals(exists);
  }

  public ExpenseResponse insert(
      UUID farmId, UUID actorId, ExpenseInput input, String description) {
    UUID id = jdbcTemplate.queryForObject(
        "INSERT INTO expense (farm_id, expense_date, category, lot_id, amount, description, created_by) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
        UUID.class,
        farmId,
        Date.valueOf(input.expenseDate()),
        input.category().name(),
        input.lotId(),
        new BigDecimal(input.amount()),
        description,
        actorId);
    return findExpense(farmId, id).orElseThrow().expense();
  }

  public Optional<ExpenseRecord> lockExpenseForUpdate(UUID farmId, UUID expenseId) {
    List<ExpenseRow> rows = jdbcTemplate.query(
        SELECT_EXPENSE + "WHERE e.farm_id = ? AND e.id = ? FOR UPDATE OF e",
        this::mapExpense,
        farmId,
        expenseId);
    return rows.stream().findFirst().map(ExpenseRow::toRecord);
  }

  public Optional<ExpenseRecord> findExpense(UUID farmId, UUID expenseId) {
    List<ExpenseRow> rows = jdbcTemplate.query(
        SELECT_EXPENSE + "WHERE e.farm_id = ? AND e.id = ?",
        this::mapExpense,
        farmId,
        expenseId);
    return rows.stream().findFirst().map(ExpenseRow::toRecord);
  }

  public ExpenseResponse update(
      UUID farmId, UUID expenseId, ExpenseInput input, String description) {
    jdbcTemplate.update(
        "UPDATE expense SET expense_date = ?, category = ?, lot_id = ?, amount = ?, description = ? "
            + "WHERE farm_id = ? AND id = ?",
        Date.valueOf(input.expenseDate()),
        input.category().name(),
        input.lotId(),
        new BigDecimal(input.amount()),
        description,
        farmId,
        expenseId);
    return findExpense(farmId, expenseId).orElseThrow().expense();
  }

  public Instant markVoided(UUID farmId, UUID expenseId, UUID actorId, String reason) {
    Timestamp voidedAt = jdbcTemplate.queryForObject(
        "UPDATE expense SET voided_at = now(), voided_by = ?, void_reason = ? "
            + "WHERE farm_id = ? AND id = ? RETURNING voided_at",
        Timestamp.class,
        actorId,
        reason,
        farmId,
        expenseId);
    return voidedAt.toInstant();
  }

  public List<ExpenseRecord> findExpenses(
      UUID farmId,
      LocalDate from,
      LocalDate to,
      UUID lotId,
      ExpenseCursor cursor,
      int fetchLimit) {
    StringBuilder sql = new StringBuilder(SELECT_EXPENSE)
        .append("WHERE e.farm_id = ? AND e.expense_date >= ? AND e.expense_date <= ? ");
    List<Object> parameters = new ArrayList<>();
    parameters.add(farmId);
    parameters.add(Date.valueOf(from));
    parameters.add(Date.valueOf(to));
    if (lotId != null) {
      sql.append("AND e.lot_id = ? ");
      parameters.add(lotId);
    }
    if (cursor != null) {
      sql.append("AND (e.expense_date, e.created_at, e.id) < (?, ?, ?) ");
      parameters.add(Date.valueOf(cursor.expenseDate()));
      parameters.add(Timestamp.from(cursor.createdAt()));
      parameters.add(cursor.id());
    }
    sql.append("ORDER BY e.expense_date DESC, e.created_at DESC, e.id DESC LIMIT ?");
    parameters.add(fetchLimit);
    return jdbcTemplate.query(sql.toString(), this::mapExpense, parameters.toArray())
        .stream()
        .map(ExpenseRow::toRecord)
        .toList();
  }

  private ExpenseRow mapExpense(ResultSet rs, int rowNum) throws SQLException {
    Timestamp voidedAt = rs.getTimestamp("voided_at");
    return new ExpenseRow(
        rs.getObject("id", UUID.class),
        rs.getObject("farm_id", UUID.class),
        rs.getDate("expense_date").toLocalDate(),
        ExpenseCategory.valueOf(rs.getString("category")),
        rs.getObject("lot_id", UUID.class),
        rs.getBigDecimal("amount"),
        rs.getString("description"),
        rs.getString("currency"),
        voidedAt == null ? null : voidedAt.toInstant(),
        rs.getTimestamp("created_at").toInstant());
  }
}
