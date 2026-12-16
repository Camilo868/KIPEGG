package com.kipegg.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.common.EggGrade;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@code US-07} egg inventory calculation, period filtering,
 * legacy sale reconciliation, RBAC, and farm isolation against PostgreSQL 16.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InventoryIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private JwtTokenService jwtTokenService;

  @Autowired
  private InventoryService inventoryService;

  @Autowired
  private ObjectMapper objectMapper;

  private UUID farmA;
  private UUID farmB;
  private UUID ownerA;
  private UUID adminA;
  private UUID operatorA;
  private UUID ownerB;
  private UUID lotA1;
  private UUID closedLotA0;
  private UUID lotB1;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @BeforeEach
  void setUpTestData() {
    farmA = UUID.randomUUID();
    farmB = UUID.randomUUID();
    ownerA = UUID.randomUUID();
    adminA = UUID.randomUUID();
    operatorA = UUID.randomUUID();
    ownerB = UUID.randomUUID();
    lotA1 = UUID.randomUUID();
    closedLotA0 = UUID.randomUUID();
    lotB1 = UUID.randomUUID();

    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) VALUES (?, ?, 'America/Bogota', 'COP', 30)",
        farmA, "Granja Inventario A");
    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) VALUES (?, ?, 'America/Bogota', 'COP', 30)",
        farmB, "Granja Inventario B");

    insertUser(ownerA, "inv_owner_" + ownerA.toString().substring(0, 8), farmA, "OWNER");
    insertUser(adminA, "inv_admin_" + adminA.toString().substring(0, 8), farmA, "ADMIN");
    insertUser(operatorA, "inv_op_" + operatorA.toString().substring(0, 8), farmA, "OPERATOR");
    insertUser(ownerB, "inv_ownerb_" + ownerB.toString().substring(0, 8), farmB, "OWNER");

    insertLot(lotA1, farmA, "INV-A1", LocalDate.of(2026, 12, 1), 500, "ACTIVE", null);
    insertLot(
        closedLotA0,
        farmA,
        "INV-A0",
        LocalDate.of(2026, 11, 1),
        200,
        "CLOSED",
        Instant.parse("2026-12-05T23:59:59Z"));
    insertLot(lotB1, farmB, "INV-B1", LocalDate.of(2026, 12, 1), 200, "ACTIVE", null);
  }

  @Test
  void computesSharedScenarioBalancesAndExcludesVoidedSales() throws Exception {
    LocalDate day1 = LocalDate.of(2026, 12, 14);
    UUID dr1 = insertDailyRecord(lotA1, day1, 410, 7);
    insertGrade(dr1, "A", 120);
    insertGrade(dr1, "AA", 180);
    insertGrade(dr1, "AAA", 103);

    insertConfirmedSaleWithAllocation(farmA, lotA1, day1, "A", 30, 1);
    insertVoidedSaleWithAllocation(farmA, lotA1, day1, "AA", 50);

    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");

    MvcResult result = mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", "2026-12-14"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asOf").value("2026-12-14"))
        .andExpect(jsonPath("$.from").doesNotExist())
        .andExpect(jsonPath("$.items.length()").value(3))
        .andReturn();

    JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString()).get("items");
    int totalAvailable = 0;
    for (JsonNode item : items) {
      String grade = item.get("grade").asText();
      int available = item.get("available").asInt();
      totalAvailable += available;
      if ("A".equals(grade)) {
        assertThat(item.get("produced").asInt()).isEqualTo(120);
        assertThat(item.get("sold").asInt()).isEqualTo(30);
        assertThat(available).isEqualTo(90);
      } else if ("AA".equals(grade)) {
        assertThat(item.get("sold").asInt()).isEqualTo(0);
        assertThat(available).isEqualTo(180);
      } else if ("AAA".equals(grade)) {
        assertThat(available).isEqualTo(103);
      }
    }
    assertThat(totalAvailable).isEqualTo(373);
    assertThat(inventoryService.getAvailableStock(farmA, lotA1, EggGrade.A, day1)).isEqualTo(90);
  }

  @Test
  void appliesFromWindowToMovementsWhileKeepingAvailableCumulativeAndSupportsClosedLots()
      throws Exception {
    LocalDate day1 = LocalDate.of(2026, 12, 10);
    LocalDate day2 = LocalDate.of(2026, 12, 14);

    UUID dr1 = insertDailyRecord(lotA1, day1, 100, 0);
    insertGrade(dr1, "A", 100);
    insertConfirmedSaleWithAllocation(farmA, lotA1, day1, "A", 20, 0);

    UUID dr2 = insertDailyRecord(lotA1, day2, 50, 0);
    insertGrade(dr2, "A", 50);
    insertConfirmedSaleWithAllocation(farmA, lotA1, day2, "A", 10, 0);

    UUID closedDr = insertDailyRecord(closedLotA0, LocalDate.of(2026, 12, 4), 60, 0);
    insertGrade(closedDr, "B", 60);

    String ownerToken = jwtTokenService.issueToken(ownerA, "owner_a");

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("asOf", "2026-12-14")
            .param("from", "2026-12-12")
            .param("lotId", lotA1.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asOf").value("2026-12-14"))
        .andExpect(jsonPath("$.from").value("2026-12-12"))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].produced").value(50))
        .andExpect(jsonPath("$.items[0].sold").value(10))
        .andExpect(jsonPath("$.items[0].available").value(120));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("asOf", "2026-12-14")
            .param("lotId", closedLotA0.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].grade").value("B"))
        .andExpect(jsonPath("$.items[0].available").value(60));
  }

  @Test
  void rejectsUnallocatedLegacySalesWith409AndEnforcesRbacDateRangeAndFarmIsolation()
      throws Exception {
    LocalDate day1 = LocalDate.of(2026, 12, 10);
    UUID dr1 = insertDailyRecord(lotA1, day1, 100, 0);
    insertGrade(dr1, "A", 100);

    UUID legacySaleId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO sale (id, farm_id, sale_date, customer_name, total_amount, status) "
            + "VALUES (?, ?, ?, 'Histórico V1', 24000.00, 'CONFIRMED')",
        legacySaleId, farmA, Date.valueOf(day1));
    jdbcTemplate.update(
        "INSERT INTO sale_item (sale_id, grade, cartons, units, unit_price, units_per_carton) "
            + "VALUES (?, 'A', 1, 30, 800.00, 30)",
        legacySaleId);

    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    String opToken = jwtTokenService.issueToken(operatorA, "operator_a");
    String ownerBToken = jwtTokenService.issueToken(ownerB, "owner_b");

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", "2026-12-14")
            .param("grade", "A"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVENTORY_RECONCILIATION_REQUIRED"));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + opToken)
            .param("asOf", "2026-12-14"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerBToken)
            .param("asOf", "2026-12-14"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", "2026-12-14")
            .param("lotId", lotB1.toString()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", "2026-12-10")
            .param("from", "2026-12-14"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
  }

  private void insertUser(UUID userId, String username, UUID farmId, String role) {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, '$2a$10$dummyhashvalueforintegrationtests123456')",
        userId, username);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, ?, true)",
        farmId, userId, role);
  }

  private void insertLot(
      UUID lotId,
      UUID farmId,
      String code,
      LocalDate entryDate,
      int birds,
      String status,
      Instant closedAt) {
    jdbcTemplate.update(
        "INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds, status, closed_at, closed_by, close_reason) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        lotId,
        farmId,
        code,
        Date.valueOf(entryDate),
        birds,
        birds,
        status,
        closedAt == null ? null : Timestamp.from(closedAt),
        closedAt == null ? null : ownerA,
        closedAt == null ? null : "Cierre de prueba");
  }

  private UUID insertDailyRecord(UUID lotId, LocalDate date, int eggsTotal, int crackedEggs) {
    UUID id = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO daily_record (id, lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality, created_by) "
            + "VALUES (?, ?, ?, 40.00, ?, ?, 0, ?)",
        id, lotId, Date.valueOf(date), eggsTotal, crackedEggs, operatorA);
    return id;
  }

  private void insertGrade(UUID dailyRecordId, String grade, int quantity) {
    jdbcTemplate.update(
        "INSERT INTO egg_grade (daily_record_id, grade, quantity) VALUES (?, ?, ?)",
        dailyRecordId, grade, quantity);
  }

  private void insertConfirmedSaleWithAllocation(
      UUID farmId,
      UUID lotId,
      LocalDate saleDate,
      String grade,
      int units,
      int cartons) {
    UUID saleId = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO sale (id, farm_id, sale_date, customer_name, total_amount, created_by, status) "
            + "VALUES (?, ?, ?, 'Cliente Prueba', ?, ?, 'CONFIRMED')",
        saleId, farmId, Date.valueOf(saleDate), units * 800.00, adminA);
    jdbcTemplate.update(
        "INSERT INTO sale_item (id, sale_id, grade, cartons, units, unit_price, units_per_carton) "
            + "VALUES (?, ?, ?, ?, ?, 800.00, 30)",
        itemId, saleId, grade, cartons, units);
    jdbcTemplate.update(
        "INSERT INTO sale_allocation (sale_item_id, sale_id, farm_id, lot_id, quantity) "
            + "VALUES (?, ?, ?, ?, ?)",
        itemId, saleId, farmId, lotId, units);
  }

  private void insertVoidedSaleWithAllocation(
      UUID farmId,
      UUID lotId,
      LocalDate saleDate,
      String grade,
      int units) {
    UUID saleId = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO sale (id, farm_id, sale_date, customer_name, total_amount, created_by, status, voided_at, voided_by, void_reason) "
            + "VALUES (?, ?, ?, 'Venta Anulada', ?, ?, 'VOIDED', now(), ?, 'Error de digitación')",
        saleId, farmId, Date.valueOf(saleDate), units * 800.00, adminA, ownerA);
    jdbcTemplate.update(
        "INSERT INTO sale_item (id, sale_id, grade, cartons, units, unit_price, units_per_carton) "
            + "VALUES (?, ?, ?, 1, ?, 800.00, 30)",
        itemId, saleId, grade, units);
    jdbcTemplate.update(
        "INSERT INTO sale_allocation (sale_item_id, sale_id, farm_id, lot_id, quantity) "
            + "VALUES (?, ?, ?, ?, ?)",
        itemId, saleId, farmId, lotId, units);
  }
}
