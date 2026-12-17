package com.kipegg.sales;

import com.kipegg.api.common.EggGrade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence operations for {@code sale}, {@code sale_item}, and {@code sale_allocation}. */
@Repository
public class SaleRepository {

  private static final String SELECT_SALE_COLUMNS =
      "SELECT s.id, s.farm_id, s.sale_date, s.customer_name, s.customer_phone, "
          + "s.purchase_location, f.currency, s.total_amount, s.status, s.voided_at, s.created_at "
          + "FROM sale s JOIN farm f ON f.id = s.farm_id ";

  private final JdbcTemplate jdbcTemplate;

  public SaleRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /** Farm configuration values required when validating and pricing a sale. */
  public record FarmContext(String timezone, String currency, int unitsPerCarton) {}

  /** Keyset cursor for deterministic descending pagination of sales. */
  public record SaleCursor(LocalDate saleDate, Instant createdAt, UUID id) {}

  /** Internal persistence wrapper pairing the API {@link SaleResponse} with {@code createdAt}. */
  public record SaleRecord(SaleResponse sale, Instant createdAt) {}

  private record SaleHeaderRow(
      UUID id,
      UUID farmId,
      LocalDate saleDate,
      String customerName,
      String customerPhone,
      String purchaseLocation,
      String currency,
      BigDecimal totalAmount,
      SaleStatus status,
      Instant voidedAt,
      Instant createdAt) {}

  private record SaleItemRow(
      UUID id,
      UUID saleId,
      EggGrade grade,
      int units,
      int cartons,
      Integer unitsPerCarton,
      BigDecimal unitPrice) {}

  private record SaleAllocationRow(UUID saleItemId, UUID lotId, int quantity) {}

  public Optional<FarmContext> findFarmContext(UUID farmId) {
    List<FarmContext> rows = jdbcTemplate.query(
        "SELECT timezone, currency, units_per_carton FROM farm WHERE id = ?",
        (rs, rowNum) -> new FarmContext(
            rs.getString("timezone"),
            rs.getString("currency"),
            rs.getInt("units_per_carton")),
        farmId);
    return rows.stream().findFirst();
  }

  private SaleHeaderRow insertSale(
      UUID farmId,
      LocalDate saleDate,
      String customerName,
      String customerPhone,
      String purchaseLocation,
      BigDecimal totalAmount,
      UUID createdBy,
      String currency) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO sale "
            + "(farm_id, sale_date, customer_name, customer_phone, purchase_location, "
            + "total_amount, created_by) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) "
            + "RETURNING id, farm_id, sale_date, customer_name, customer_phone, "
            + "purchase_location, ?::varchar(3) AS currency, total_amount, status, "
            + "voided_at, created_at",
        (rs, rowNum) -> mapSaleHeader(rs),
        farmId,
        Date.valueOf(saleDate),
        customerName,
        customerPhone,
        purchaseLocation,
        totalAmount,
        createdBy,
        currency);
  }

  public UUID insertSaleItem(
      UUID saleId,
      EggGrade grade,
      int cartons,
      int units,
      BigDecimal unitPrice,
      Integer unitsPerCarton) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO sale_item "
            + "(sale_id, grade, cartons, units, unit_price, units_per_carton) "
            + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
        UUID.class,
        saleId,
        grade.name(),
        cartons,
        units,
        unitPrice,
        unitsPerCarton);
  }

  public void insertSaleAllocation(
      UUID saleItemId, UUID saleId, UUID farmId, UUID lotId, int quantity) {
    jdbcTemplate.update(
        "INSERT INTO sale_allocation (sale_item_id, sale_id, farm_id, lot_id, quantity) "
            + "VALUES (?, ?, ?, ?, ?)",
        saleItemId,
        saleId,
        farmId,
        lotId,
        quantity);
  }

  public Optional<SaleResponse> findSale(UUID farmId, UUID saleId) {
    List<SaleHeaderRow> headers = jdbcTemplate.query(
        SELECT_SALE_COLUMNS + "WHERE s.farm_id = ? AND s.id = ?",
        (rs, rowNum) -> mapSaleHeader(rs),
        farmId,
        saleId);
    return hydrateSales(headers).stream().map(SaleRecord::sale).findFirst();
  }

  public Optional<SaleRecord> lockSaleForUpdate(UUID farmId, UUID saleId) {
    List<SaleHeaderRow> headers = jdbcTemplate.query(
        SELECT_SALE_COLUMNS + "WHERE s.farm_id = ? AND s.id = ? FOR UPDATE OF s",
        (rs, rowNum) -> mapSaleHeader(rs),
        farmId,
        saleId);
    return hydrateSales(headers).stream().findFirst();
  }

  public Instant markSaleVoided(UUID farmId, UUID saleId, UUID voidedBy, String reason) {
    Timestamp voidedAt = jdbcTemplate.queryForObject(
        "UPDATE sale "
            + "SET status = 'VOIDED', voided_at = now(), voided_by = ?, void_reason = ? "
            + "WHERE farm_id = ? AND id = ? "
            + "RETURNING voided_at",
        Timestamp.class,
        voidedBy,
        reason,
        farmId,
        saleId);
    return voidedAt.toInstant();
  }

  public List<SaleRecord> findSales(
      UUID farmId,
      LocalDate from,
      LocalDate to,
      SaleCursor cursor,
      int limitPlusOne) {
    List<SaleHeaderRow> headers;
    if (cursor == null) {
      headers = jdbcTemplate.query(
          SELECT_SALE_COLUMNS
              + "WHERE s.farm_id = ? AND s.sale_date >= ? AND s.sale_date <= ? "
              + "ORDER BY s.sale_date DESC, s.created_at DESC, s.id DESC "
              + "LIMIT ?",
          (rs, rowNum) -> mapSaleHeader(rs),
          farmId,
          Date.valueOf(from),
          Date.valueOf(to),
          limitPlusOne);
    } else {
      headers = jdbcTemplate.query(
          SELECT_SALE_COLUMNS
              + "WHERE s.farm_id = ? AND s.sale_date >= ? AND s.sale_date <= ? "
              + "AND (s.sale_date, s.created_at, s.id) < (?, ?, ?) "
              + "ORDER BY s.sale_date DESC, s.created_at DESC, s.id DESC "
              + "LIMIT ?",
          (rs, rowNum) -> mapSaleHeader(rs),
          farmId,
          Date.valueOf(from),
          Date.valueOf(to),
          Date.valueOf(cursor.saleDate()),
          Timestamp.from(cursor.createdAt()),
          cursor.id(),
          limitPlusOne);
    }
    return hydrateSales(headers);
  }

  /**
   * Exposed for {@link SaleService} when creating a sale via {@link #insertSale}.
   * Declared public within {@code com.kipegg.sales} to reuse header row mapping.
   */
  public record CreatedSaleHeader(
      UUID id,
      UUID farmId,
      LocalDate saleDate,
      String customerName,
      String customerPhone,
      String purchaseLocation,
      String currency,
      BigDecimal totalAmount,
      SaleStatus status,
      Instant voidedAt) {}

  public CreatedSaleHeader createSaleHeader(
      UUID farmId,
      LocalDate saleDate,
      String customerName,
      String customerPhone,
      String purchaseLocation,
      BigDecimal totalAmount,
      UUID createdBy,
      String currency) {
    SaleHeaderRow row = insertSale(
        farmId,
        saleDate,
        customerName,
        customerPhone,
        purchaseLocation,
        totalAmount,
        createdBy,
        currency);
    return new CreatedSaleHeader(
        row.id(),
        row.farmId(),
        row.saleDate(),
        row.customerName(),
        row.customerPhone(),
        row.purchaseLocation(),
        row.currency(),
        row.totalAmount(),
        row.status(),
        row.voidedAt());
  }

  public SaleResponse toCreatedResponse(
      CreatedSaleHeader header, List<SaleLineResponse> items) {
    return new SaleResponse(
        header.id(),
        header.farmId(),
        header.saleDate(),
        header.customerName(),
        header.customerPhone(),
        header.purchaseLocation(),
        items,
        header.currency(),
        formatMoney(header.totalAmount()),
        header.status(),
        header.voidedAt(),
        AllocationStatus.COMPLETE);
  }

  private List<SaleRecord> hydrateSales(List<SaleHeaderRow> headers) {
    if (headers.isEmpty()) {
      return List.of();
    }

    List<UUID> saleIds = headers.stream().map(SaleHeaderRow::id).toList();
    String inClause = placeholders(saleIds.size());
    Object[] saleIdArgs = saleIds.toArray();

    List<SaleItemRow> itemRows = jdbcTemplate.query(
        "SELECT id, sale_id, grade, units, cartons, units_per_carton, unit_price "
            + "FROM sale_item WHERE sale_id IN (" + inClause + ") ORDER BY sale_id, id",
        (rs, rowNum) -> mapSaleItem(rs),
        saleIdArgs);

    List<SaleAllocationRow> allocationRows = jdbcTemplate.query(
        "SELECT sale_item_id, lot_id, quantity "
            + "FROM sale_allocation WHERE sale_id IN (" + inClause + ") "
            + "ORDER BY sale_item_id, lot_id",
        (rs, rowNum) -> new SaleAllocationRow(
            rs.getObject("sale_item_id", UUID.class),
            rs.getObject("lot_id", UUID.class),
            rs.getInt("quantity")),
        saleIdArgs);

    Map<UUID, List<SaleAllocationDto>> allocationsByItem = new LinkedHashMap<>();
    for (SaleAllocationRow row : allocationRows) {
      allocationsByItem
          .computeIfAbsent(row.saleItemId(), ignored -> new ArrayList<>())
          .add(new SaleAllocationDto(row.lotId(), row.quantity()));
    }

    Map<UUID, List<SaleLineResponse>> linesBySale = new LinkedHashMap<>();
    Map<UUID, Boolean> completeBySale = new LinkedHashMap<>();
    for (SaleItemRow item : itemRows) {
      List<SaleAllocationDto> itemAllocations =
          allocationsByItem.getOrDefault(item.id(), List.of());
      long allocatedUnits = itemAllocations.stream()
          .mapToLong(SaleAllocationDto::quantity)
          .sum();
      boolean itemComplete = allocatedUnits == item.units();
      completeBySale.merge(item.saleId(), itemComplete, Boolean::logicalAnd);

      linesBySale
          .computeIfAbsent(item.saleId(), ignored -> new ArrayList<>())
          .add(new SaleLineResponse(
              item.id(),
              item.grade(),
              item.units(),
              item.cartons(),
              item.unitsPerCarton(),
              formatMoney(item.unitPrice()),
              itemAllocations));
    }

    List<SaleRecord> records = new ArrayList<>(headers.size());
    for (SaleHeaderRow header : headers) {
      List<SaleLineResponse> lines = linesBySale.getOrDefault(header.id(), List.of());
      boolean allComplete = !lines.isEmpty() && completeBySale.getOrDefault(header.id(), false);
      AllocationStatus allocationStatus =
          allComplete ? AllocationStatus.COMPLETE : AllocationStatus.LEGACY_UNALLOCATED;

      SaleResponse response = new SaleResponse(
          header.id(),
          header.farmId(),
          header.saleDate(),
          header.customerName(),
          header.customerPhone(),
          header.purchaseLocation(),
          lines,
          header.currency(),
          formatMoney(header.totalAmount()),
          header.status(),
          header.voidedAt(),
          allocationStatus);
      records.add(new SaleRecord(response, header.createdAt()));
    }
    return records;
  }

  private static String placeholders(int count) {
    return String.join(", ", Collections.nCopies(count, "?"));
  }

  private static String formatMoney(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  private static SaleHeaderRow mapSaleHeader(ResultSet rs) throws SQLException {
    Timestamp voidedTs = rs.getTimestamp("voided_at");
    return new SaleHeaderRow(
        rs.getObject("id", UUID.class),
        rs.getObject("farm_id", UUID.class),
        rs.getDate("sale_date").toLocalDate(),
        rs.getString("customer_name"),
        rs.getString("customer_phone"),
        rs.getString("purchase_location"),
        rs.getString("currency"),
        rs.getBigDecimal("total_amount"),
        SaleStatus.valueOf(rs.getString("status")),
        voidedTs == null ? null : voidedTs.toInstant(),
        rs.getTimestamp("created_at").toInstant());
  }

  private static SaleItemRow mapSaleItem(ResultSet rs) throws SQLException {
    Integer unitsPerCarton = rs.getObject("units_per_carton", Integer.class);
    return new SaleItemRow(
        rs.getObject("id", UUID.class),
        rs.getObject("sale_id", UUID.class),
        EggGrade.valueOf(rs.getString("grade")),
        rs.getInt("units"),
        rs.getInt("cartons"),
        unitsPerCarton,
        rs.getBigDecimal("unit_price"));
  }
}
