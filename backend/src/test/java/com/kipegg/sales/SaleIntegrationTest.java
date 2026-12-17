package com.kipegg.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.common.EggGrade;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@code US-08} sales registration, server-side totals, stock validation,
 * idempotency, cursor pagination, RBAC, and sale voiding with stock restoration.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SaleIntegrationTest {

  private static final ZoneId FARM_ZONE = ZoneId.of("America/Bogota");

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private JwtTokenService jwtTokenService;

  @Autowired
  private ObjectMapper objectMapper;

  private UUID farmA;
  private UUID farmB;
  private UUID ownerA;
  private UUID adminA;
  private UUID operatorA;
  private UUID ownerB;
  private UUID lotA1;
  private UUID lotA2;
  private UUID lotB1;
  private LocalDate today;
  private LocalDate yesterday;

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
    lotA2 = UUID.randomUUID();
    lotB1 = UUID.randomUUID();
    today = LocalDate.now(FARM_ZONE);
    yesterday = today.minusDays(1);

    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) "
            + "VALUES (?, ?, 'America/Bogota', 'COP', 30)",
        farmA,
        "Granja Ventas A");
    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) "
            + "VALUES (?, ?, 'America/Bogota', 'COP', 30)",
        farmB,
        "Granja Ventas B");

    insertUser(ownerA, "sal_owner_" + ownerA.toString().substring(0, 8), farmA, "OWNER");
    insertUser(adminA, "sal_admin_" + adminA.toString().substring(0, 8), farmA, "ADMIN");
    insertUser(operatorA, "sal_op_" + operatorA.toString().substring(0, 8), farmA, "OPERATOR");
    insertUser(ownerB, "sal_ownerb_" + ownerB.toString().substring(0, 8), farmB, "OWNER");

    LocalDate entryDate = today.minusDays(10);
    insertLot(lotA1, farmA, "SAL-A1", entryDate, 500);
    insertLot(lotA2, farmA, "SAL-A2", entryDate, 300);
    insertLot(lotB1, farmB, "SAL-B1", entryDate, 250);

    // Seed 403 grade-A eggs on lotA1 and 100 grade-A eggs on lotA2 for shared scenario tests.
    insertDailyClassification(lotA1, yesterday, 410, 7, EggGrade.A, 403);
    insertDailyClassification(lotA2, yesterday, 100, 0, EggGrade.A, 100);
  }

  @Test
  void sharedScenarioCreatesSaleUpdatesInventoryAndRejectsOversell() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");

    Map<String, Object> salePayload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Consumidor final",
        "customerPhone", "3001234567",
        "purchaseLocation", "Tienda Centro",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 30,
            "cartons", 1,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 30)))));

    MvcResult createResult = mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header("X-Trace-Id", "trace-us08-shared")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(salePayload)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.farmId").value(farmA.toString()))
        .andExpect(jsonPath("$.customerName").value("Consumidor final"))
        .andExpect(jsonPath("$.customerPhone").value("3001234567"))
        .andExpect(jsonPath("$.purchaseLocation").value("Tienda Centro"))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.total").value("24000.00"))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.allocationStatus").value("COMPLETE"))
        .andExpect(jsonPath("$.items[0].unitsPerCarton").value(30))
        .andReturn();

    UUID saleId = UUID.fromString(
        objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText());

    // Inventory on lotA1 must reflect 403 - 30 = 373 available eggs.
    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", today.toString())
            .param("lotId", lotA1.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].produced").value(403))
        .andExpect(jsonPath("$.items[0].sold").value(30))
        .andExpect(jsonPath("$.items[0].available").value(373));

    // Audit event recorded for SALE_CREATED with matching traceId.
    Map<String, Object> auditRow = jdbcTemplate.queryForMap(
        "SELECT action, entity_type, actor_user_id, trace_id FROM audit_event WHERE entity_id = ?",
        saleId);
    assertThat(auditRow.get("action")).isEqualTo("SALE_CREATED");
    assertThat(auditRow.get("entity_type")).isEqualTo("SALE");
    assertThat(auditRow.get("actor_user_id")).isEqualTo(adminA);
    assertThat(auditRow.get("trace_id")).isEqualTo("trace-us08-shared");

    // Attempting to oversell 374 eggs from lotA1 must fail with 409 INSUFFICIENT_STOCK.
    Map<String, Object> oversellPayload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Mayorista",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 374,
            "cartons", 12,
            "unitPrice", "750.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 374)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(oversellPayload)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

    // Split across two lines for the same (lotA1, A) totaling 374 must also be rejected.
    Map<String, Object> multiLineOversell = Map.of(
        "saleDate", today.toString(),
        "customerName", "Mayorista Split",
        "items", List.of(
            Map.of(
                "grade", "A",
                "units", 200,
                "unitPrice", "750.00",
                "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 200))),
            Map.of(
                "grade", "A",
                "units", 174,
                "unitPrice", "760.00",
                "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 174)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(multiLineOversell)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

    // Inventory stays untouched at 373.
    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", today.toString())
            .param("lotId", lotA1.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].available").value(373));
  }

  @Test
  void supportsIdempotencyReplayAndRejectsReusedKeyWithDifferentPayload() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    UUID idemKey = UUID.randomUUID();

    Map<String, Object> payload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Cliente Frecuente",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 30,
            "cartons", 1,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 30)))));

    MvcResult first = mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", idemKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(payload)))
        .andExpect(status().isCreated())
        .andReturn();

    MvcResult replay = mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", idemKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(payload)))
        .andExpect(status().isCreated())
        .andReturn();

    assertThat(replay.getResponse().getContentAsString())
        .isEqualTo(first.getResponse().getContentAsString());

    // Stock deducted once (373 left, not 343).
    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("asOf", today.toString())
            .param("lotId", lotA1.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].available").value(373));

    Map<String, Object> alteredPayload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Otro Cliente",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 10,
            "cartons", 0,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 10)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", idemKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(alteredPayload)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
  }

  @Test
  void ownerCanVoidSaleRestoringInventoryWhileAdminAndSecondVoidAreRejected() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    String ownerToken = jwtTokenService.issueToken(ownerA, "owner_a");
    String operatorToken = jwtTokenService.issueToken(operatorA, "operator_a");

    Map<String, Object> payload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Tienda Local",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 30,
            "cartons", 1,
            "unitPrice", "850.00",
            "allocations", List.of(
                Map.of("lotId", lotA1.toString(), "quantity", 20),
                Map.of("lotId", lotA2.toString(), "quantity", 10)))));

    MvcResult createRes = mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(payload)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.total").value("25500.00"))
        .andReturn();

    UUID saleId = UUID.fromString(
        objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText());

    // ADMIN and OPERATOR cannot void sales.
    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Corrección\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Corrección\"}"))
        .andExpect(status().isForbidden());

    // OWNER voids with idempotency.
    UUID voidKey = UUID.randomUUID();
    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", voidKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Cliente canceló pedido\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("VOIDED"))
        .andExpect(jsonPath("$.voidedAt").isNotEmpty());

    // Replay returns 200 VOIDED.
    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", voidKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Cliente canceló pedido\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("VOIDED"));

    // New key on already voided sale fails with 409 SALE_ALREADY_VOIDED.
    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Segundo intento\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SALE_ALREADY_VOIDED"));

    // Stock restored on both lots (lotA1 -> 403, lotA2 -> 100).
    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("asOf", today.toString())
            .param("lotId", lotA1.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].available").value(403));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("asOf", today.toString())
            .param("lotId", lotA2.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].available").value(100));

    Integer voidAuditCount = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM audit_event WHERE entity_id = ? AND action = 'SALE_VOIDED'",
        Integer.class,
        saleId);
    assertThat(voidAuditCount).isEqualTo(1);
  }

  @Test
  void enforcesBusinessValidationsFarmIsolationReconciliationAndPagination() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    String operatorToken = jwtTokenService.issueToken(operatorA, "operator_a");
    String otherOwnerToken = jwtTokenService.issueToken(ownerB, "owner_b");

    // 1. Cross-farm lot rejected with 404.
    Map<String, Object> crossFarmLot = Map.of(
        "saleDate", today.toString(),
        "customerName", "Cliente Cruzado",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 10,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotB1.toString(), "quantity", 10)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(crossFarmLot)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    // 2. Allocation sum mismatch, excessive cartons, duplicate lot, future date -> 422.
    Map<String, Object> invalidSale = Map.of(
        "saleDate", today.plusDays(1).toString(),
        "customerName", "Cliente Inválido",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 30,
            "cartons", 2,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 25)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(invalidSale)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

    // 3. Create 3 valid sales and verify pagination, getSale, and farm/role isolation.
    UUID firstSaleId = createSimpleSale(adminToken, yesterday, 10);
    createSimpleSale(adminToken, today, 15);
    createSimpleSale(adminToken, today, 20);

    MvcResult page1 = mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("from", yesterday.toString())
            .param("to", today.toString())
            .param("limit", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.nextCursor").isNotEmpty())
        .andReturn();

    String nextCursor = objectMapper.readTree(page1.getResponse().getContentAsString())
        .get("nextCursor")
        .asText();

    MvcResult page2 = mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("from", yesterday.toString())
            .param("to", today.toString())
            .param("limit", "2")
            .param("cursor", nextCursor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(firstSaleId.toString()))
        .andReturn();

    JsonNode page2Json = objectMapper.readTree(page2.getResponse().getContentAsString());
    assertThat(page2Json.get("nextCursor").isNull()).isTrue();

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales/" + firstSaleId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(firstSaleId.toString()));

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales/" + firstSaleId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorToken))
        .andExpect(status().isForbidden());

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales/" + firstSaleId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherOwnerToken))
        .andExpect(status().isNotFound());

    // 4. Legacy unallocated sale blocks new sale of matching grade with 409.
    UUID legacySaleId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO sale (id, farm_id, sale_date, customer_name, total_amount, created_by) "
            + "VALUES (?, ?, ?, 'Histórico V1', 8000.00, ?)",
        legacySaleId,
        farmA,
        Date.valueOf(yesterday),
        ownerA);
    jdbcTemplate.update(
        "INSERT INTO sale_item (sale_id, grade, cartons, units, unit_price, units_per_carton) "
            + "VALUES (?, 'A', 0, 10, 800.00, NULL)",
        legacySaleId);

    Map<String, Object> blockedPayload = Map.of(
        "saleDate", today.toString(),
        "customerName", "Bloqueada",
        "items", List.of(Map.of(
            "grade", "A",
            "units", 5,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", 5)))));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(blockedPayload)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVENTORY_RECONCILIATION_REQUIRED"));

    // Listing still exposes legacy sale as LEGACY_UNALLOCATED.
    mockMvc.perform(get("/api/v1/farms/" + farmA + "/sales/" + legacySaleId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.allocationStatus").value("LEGACY_UNALLOCATED"));
  }

  private UUID createSimpleSale(String token, LocalDate date, int units) throws Exception {
    Map<String, Object> payload = Map.of(
        "saleDate", date.toString(),
        "customerName", "Cliente " + units,
        "items", List.of(Map.of(
            "grade", "A",
            "units", units,
            "cartons", 0,
            "unitPrice", "800.00",
            "allocations", List.of(Map.of("lotId", lotA1.toString(), "quantity", units)))));

    MvcResult result = mockMvc.perform(post("/api/v1/farms/" + farmA + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(payload)))
        .andExpect(status().isCreated())
        .andReturn();
    return UUID.fromString(
        objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
  }

  private void insertUser(UUID userId, String username, UUID farmId, String role) {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash, full_name) VALUES (?, ?, 'hash', ?)",
        userId,
        username,
        username);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, ?, true)",
        farmId,
        userId,
        role);
  }

  private void insertLot(
      UUID lotId, UUID farmId, String code, LocalDate entryDate, int initialBirds) {
    jdbcTemplate.update(
        "INSERT INTO lot "
            + "(id, farm_id, code, entry_date, initial_birds, current_birds, status, closed_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', NULL)",
        lotId,
        farmId,
        code,
        Date.valueOf(entryDate),
        initialBirds,
        initialBirds);
  }

  private void insertDailyClassification(
      UUID lotId, LocalDate recordDate, int eggsTotal, int cracked, EggGrade grade, int quantity) {
    UUID dailyId = jdbcTemplate.queryForObject(
        "INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality) "
            + "VALUES (?, ?, 40.00, ?, ?, 0) RETURNING id",
        UUID.class,
        lotId,
        Date.valueOf(recordDate),
        eggsTotal,
        cracked);
    jdbcTemplate.update(
        "INSERT INTO egg_classification (daily_record_id, grade, quantity) VALUES (?, ?, ?)",
        dailyId,
        grade.name(),
        quantity);
  }
}
