package com.kipegg.population;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.web.TraceContext;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * End-to-end integration tests for {@code US-04} population adjustments, transfers,
 * RBAC, idempotency, cursor pagination, and audit logging against PostgreSQL 16.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PopulationIntegrationTest {

  private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private JwtTokenService jwtTokenService;

  @Autowired
  private PopulationService populationService;

  @Autowired
  private ObjectMapper objectMapper;

  private UUID farmA;
  private UUID farmB;
  private UUID ownerA;
  private UUID adminA;
  private UUID operatorA;
  private UUID ownerB;
  private UUID activeLotA1;
  private UUID activeLotA2;
  private UUID closedLotA0;
  private UUID activeLotB1;
  private LocalDate today;
  private LocalDate entryDate;
  private LocalDate closedDate;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @BeforeEach
  void setUpTestFarmData() {
    today = LocalDate.now(BOGOTA);
    entryDate = today.minusDays(10);
    closedDate = today.minusDays(2);

    farmA = UUID.randomUUID();
    farmB = UUID.randomUUID();
    ownerA = UUID.randomUUID();
    adminA = UUID.randomUUID();
    operatorA = UUID.randomUUID();
    ownerB = UUID.randomUUID();
    activeLotA1 = UUID.randomUUID();
    activeLotA2 = UUID.randomUUID();
    closedLotA0 = UUID.randomUUID();
    activeLotB1 = UUID.randomUUID();

    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) VALUES (?, ?, ?, 'COP', 30)",
        farmA, "Granja Prueba A", "America/Bogota");
    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency, units_per_carton) VALUES (?, ?, ?, 'COP', 30)",
        farmB, "Granja Prueba B", "America/Bogota");

    insertUser(ownerA, "owner_" + ownerA.toString().substring(0, 8), farmA, "OWNER");
    insertUser(adminA, "admin_" + adminA.toString().substring(0, 8), farmA, "ADMIN");
    insertUser(operatorA, "op_" + operatorA.toString().substring(0, 8), farmA, "OPERATOR");
    insertUser(ownerB, "ownerb_" + ownerB.toString().substring(0, 8), farmB, "OWNER");

    insertLot(activeLotA1, farmA, "LOT-A1", entryDate, 500, 500, "ACTIVE", null, null, null);
    insertLot(activeLotA2, farmA, "LOT-A2", entryDate, 100, 100, "ACTIVE", null, null, null);
    insertLot(
        closedLotA0,
        farmA,
        "LOT-A0",
        entryDate.minusDays(30),
        200,
        50,
        "CLOSED",
        closedDate.atTime(18, 0).atZone(BOGOTA).toInstant(),
        ownerA,
        "Fin de ciclo");
    insertLot(activeLotB1, farmB, "LOT-B1", entryDate, 250, 250, "ACTIVE", null, null, null);
  }

  @Test
  void operatorRecordsMortalityAndAuditEventWhileAdditionIsForbidden() throws Exception {
    String opToken = jwtTokenService.issueToken(operatorA, "operator_a");
    UUID key = UUID.randomUUID();

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + opToken)
            .header("Idempotency-Key", key.toString())
            .header(TraceContext.HEADER_NAME, "trace-op-mortality")
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "MORTALITY", 4, "Baja en galpón")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.lotId").value(activeLotA1.toString()))
        .andExpect(jsonPath("$.eventType").value("MORTALITY"))
        .andExpect(jsonPath("$.quantity").value(4))
        .andExpect(jsonPath("$.createdBy").value(operatorA.toString()));

    assertThat(currentBirdsOf(activeLotA1)).isEqualTo(496);

    Integer auditCount = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM audit_event "
            + "WHERE farm_id = ? AND actor_user_id = ? AND action = 'POPULATION_EVENT_RECORDED' AND trace_id = ?",
        Integer.class,
        farmA,
        operatorA,
        "trace-op-mortality");
    assertThat(auditCount).isEqualTo(1);

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + opToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "ADDITION", 10, "Ingreso no autorizado")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void closedLotAllowsHistoricalOwnerAdjustmentUpToCloseDateAndRejectsOthers() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    String ownerToken = jwtTokenService.issueToken(ownerA, "owner_a");

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + closedLotA0 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(closedDate, "MORTALITY", 5, "Ajuste admin")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOT_CLOSED"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + closedLotA0 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "MORTALITY", 5, "Fecha posterior al cierre")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields[0].field").value("eventDate"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + closedLotA0 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(closedDate, "MORTALITY", 5, "Corrección histórica de cierre")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.eventType").value("MORTALITY"))
        .andExpect(jsonPath("$.quantity").value(5));

    assertThat(currentBirdsOf(closedLotA0)).isEqualTo(45);
  }

  @Test
  void rejectsInsufficientBirdsAndInvalidOperationalDates() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "MORTALITY", 101, "Excede disponibles")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_BIRDS"));

    assertThat(currentBirdsOf(activeLotA2)).isEqualTo(100);

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(entryDate.minusDays(1), "ADDITION", 5, "Antes de ingreso")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today.plusDays(1), "ADDITION", 5, "Fecha futura")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
  }

  @Test
  void transfersBirdsAtomicallyAndEnforcesFarmIsolationAndPermissions() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    String opToken = jwtTokenService.issueToken(operatorA, "operator_a");
    String ownerBToken = jwtTokenService.issueToken(ownerB, "owner_b");

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/population-transfers")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + opToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(transferJson(activeLotA1, activeLotA2, today, 25, "Operador no permitido")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/population-transfers")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(transferJson(activeLotA1, activeLotA1, today, 10, "Mismo lote")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/population-transfers")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(transferJson(activeLotA1, activeLotB1, today, 10, "Otra granja")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerBToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "MORTALITY", 1, "Acceso cruzado")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    MvcResult result = mockMvc.perform(post("/api/v1/farms/" + farmA + "/population-transfers")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(transferJson(activeLotA1, activeLotA2, today, 25, "Reubicación de galpón")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.transferId").isNotEmpty())
        .andExpect(jsonPath("$.source.eventType").value("TRANSFER_OUT"))
        .andExpect(jsonPath("$.source.quantity").value(25))
        .andExpect(jsonPath("$.destination.eventType").value("TRANSFER_IN"))
        .andExpect(jsonPath("$.destination.quantity").value(25))
        .andReturn();

    JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
    assertThat(json.get("source").get("transferId").asText())
        .isEqualTo(json.get("transferId").asText());
    assertThat(json.get("destination").get("transferId").asText())
        .isEqualTo(json.get("transferId").asText());

    assertThat(currentBirdsOf(activeLotA1)).isEqualTo(475);
    assertThat(currentBirdsOf(activeLotA2)).isEqualTo(125);
  }

  @Test
  void idempotencyReplaysResponseWithoutDoubleDeductionAndRejectsPayloadMismatch() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");
    UUID key = UUID.randomUUID();
    String payload = adjustmentJson(today, "ADDITION", 15, "Ingreso lote nuevo");

    MvcResult first = mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(payload))
        .andExpect(status().isCreated())
        .andReturn();

    MvcResult replay = mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(payload))
        .andExpect(status().isCreated())
        .andReturn();

    assertThat(replay.getResponse().getContentAsString())
        .isEqualTo(first.getResponse().getContentAsString());
    assertThat(currentBirdsOf(activeLotA2)).isEqualTo(115);

    mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA2 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(adjustmentJson(today, "ADDITION", 20, "Cantidad alterada")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
  }

  @Test
  void paginatesEventsWithOpaqueCursorAndAppliesDailyMortalityOnce() throws Exception {
    String adminToken = jwtTokenService.issueToken(adminA, "admin_a");

    for (int i = 1; i <= 3; i++) {
      mockMvc.perform(post("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
              .header("Idempotency-Key", UUID.randomUUID().toString())
              .contentType(MediaType.APPLICATION_JSON)
              .content(adjustmentJson(today.minusDays(3 - i), "MORTALITY", i, "Evento " + i)))
          .andExpect(status().isCreated());
    }

    MvcResult page1 = mockMvc.perform(get("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("limit", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.nextCursor").isNotEmpty())
        .andReturn();

    String nextCursor = objectMapper.readTree(page1.getResponse().getContentAsString())
        .get("nextCursor")
        .asText();

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("cursor", nextCursor)
            .param("limit", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());

    mockMvc.perform(get("/api/v1/farms/" + farmA + "/lots/" + activeLotA1 + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
            .param("cursor", "invalid-cursor"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

    UUID dailyRecordId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO daily_record (id, lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality, created_by) "
            + "VALUES (?, ?, ?, 40.00, 380, 5, 2, ?)",
        dailyRecordId, activeLotA1, Date.valueOf(today), operatorA);

    AuthenticatedUser actor = new AuthenticatedUser(operatorA, "operator_a");
    Optional<PopulationEventResponse> dailyEvent = populationService.applyDailyRecordMortality(
        farmA, activeLotA1, dailyRecordId, today, 2, actor);

    assertThat(dailyEvent).isPresent();
    assertThat(dailyEvent.get().dailyRecordId()).isEqualTo(dailyRecordId);
    assertThat(currentBirdsOf(activeLotA1)).isEqualTo(492);

    assertThatThrownBy(() -> populationService.applyDailyRecordMortality(
        farmA, activeLotA1, dailyRecordId, today, 2, actor))
        .isInstanceOf(DuplicateKeyException.class);
    assertThat(currentBirdsOf(activeLotA1)).isEqualTo(492);

    assertThatThrownBy(() -> populationService.applyDailyRecordMortality(
        farmA, closedLotA0, UUID.randomUUID(), today, 1, actor))
        .isInstanceOf(ApiException.class);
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
      LocalDate entry,
      int initialBirds,
      int currentBirds,
      String status,
      Instant closedAt,
      UUID closedBy,
      String closeReason) {
    jdbcTemplate.update(
        "INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds, status, closed_at, closed_by, close_reason) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        lotId,
        farmId,
        code,
        Date.valueOf(entry),
        initialBirds,
        currentBirds,
        status,
        closedAt == null ? null : Timestamp.from(closedAt),
        closedBy,
        closeReason);
  }

  private int currentBirdsOf(UUID lotId) {
    Integer count = jdbcTemplate.queryForObject(
        "SELECT current_birds FROM lot WHERE id = ?",
        Integer.class,
        lotId);
    return count == null ? -1 : count;
  }

  private static String adjustmentJson(LocalDate date, String type, int quantity, String reason) {
    return """
        {
          "eventDate": "%s",
          "eventType": "%s",
          "quantity": %d,
          "reason": "%s"
        }
        """.formatted(date, type, quantity, reason);
  }

  private static String transferJson(
      UUID sourceLotId,
      UUID destinationLotId,
      LocalDate date,
      int quantity,
      String reason) {
    return """
        {
          "sourceLotId": "%s",
          "destinationLotId": "%s",
          "eventDate": "%s",
          "quantity": %d,
          "reason": "%s"
        }
        """.formatted(sourceLotId, destinationLotId, date, quantity, reason);
  }
}
