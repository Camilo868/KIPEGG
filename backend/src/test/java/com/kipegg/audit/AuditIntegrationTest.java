package com.kipegg.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.web.TraceContext;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@code US-17}: owner-only audit queries, timezone windows,
 * cursor pagination, farm isolation, cross-module audit writes, secret redaction,
 * and traceId correlation on failed actions against PostgreSQL 16.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class AuditIntegrationTest {

  private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JwtTokenService jwtTokenService;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private AuditRecorder auditRecorder;

  private UUID ownerA;
  private UUID adminA;
  private UUID operatorA;
  private UUID ownerB;
  private String ownerAName;
  private String adminAName;
  private String operatorAName;
  private String ownerBName;
  private LocalDate farmToday;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @BeforeEach
  void setUpUsers() {
    ownerA = UUID.randomUUID();
    adminA = UUID.randomUUID();
    operatorA = UUID.randomUUID();
    ownerB = UUID.randomUUID();
    ownerAName = "aud_owner_" + shortId(ownerA);
    adminAName = "aud_admin_" + shortId(adminA);
    operatorAName = "aud_op_" + shortId(operatorA);
    ownerBName = "aud_other_" + shortId(ownerB);
    farmToday = LocalDate.now(BOGOTA);

    String encoded = passwordEncoder.encode("ValidPassword123!");
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, ?)",
        ownerA, ownerAName, encoded);
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, ?)",
        adminA, adminAName, encoded);
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, ?)",
        operatorA, operatorAName, encoded);
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, ?)",
        ownerB, ownerBName, encoded);
  }

  @Test
  void recordsSharedOperationalEventsAndRestrictsQueryToFarmOwnerOnly(CapturedOutput output)
      throws Exception {
    String farmJson = mockMvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .header(TraceContext.HEADER_NAME, "trace-farm-a")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Granja Auditoría A\",\"timezone\":\"America/Bogota\"}"))
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();
    UUID farmA = UUID.fromString(objectMapper.readTree(farmJson).get("id").asText());

    String farmBJson = mockMvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerB, ownerBName))
            .header(TraceContext.HEADER_NAME, "trace-farm-b")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Granja Ajena B\",\"timezone\":\"America/Bogota\"}"))
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();
    UUID farmB = UUID.fromString(objectMapper.readTree(farmBJson).get("id").asText());

    mockMvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmA, adminA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .header(TraceContext.HEADER_NAME, "trace-member-admin")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"ADMIN\",\"active\":true}"))
        .andExpect(status().isOk());

    mockMvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmA, operatorA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .header(TraceContext.HEADER_NAME, "trace-member-op")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"OPERATOR\",\"active\":true}"))
        .andExpect(status().isOk());

    mockMvc.perform(patch("/api/v1/farms/{farmId}", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .header(TraceContext.HEADER_NAME, "trace-farm-patch")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"unitsPerCarton\":24}"))
        .andExpect(status().isOk());

    UUID lotA1 = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds, status) "
            + "VALUES (?, ?, 'LOT-A1', ?, 500, 500, 'ACTIVE')",
        lotA1, farmA, Date.valueOf(farmToday.minusDays(5)));

    mockMvc.perform(post("/api/v1/farms/{farmId}/lots/{lotId}/daily-records", farmA, lotA1)
            .header(HttpHeaders.AUTHORIZATION, bearer(operatorA, operatorAName))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header(TraceContext.HEADER_NAME, "trace-daily-1")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"recordDate":"%s","feedKg":"42.50","eggsTotal":410,"crackedEggs":7,"mortality":1,
                 "grades":[{"grade":"A","quantity":120},{"grade":"AA","quantity":180},{"grade":"AAA","quantity":103}]}
                """.formatted(farmToday)))
        .andExpect(status().isCreated());

    mockMvc.perform(post("/api/v1/farms/{farmId}/lots/{lotId}/population-events", farmA, lotA1)
            .header(HttpHeaders.AUTHORIZATION, bearer(adminA, adminAName))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header(TraceContext.HEADER_NAME, "trace-pop-add")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"eventDate":"%s","eventType":"ADDITION","quantity":5,"reason":"Reposición"}
                """.formatted(farmToday)))
        .andExpect(status().isCreated());

    String saleBody = mockMvc.perform(post("/api/v1/farms/{farmId}/sales", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(adminA, adminAName))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header(TraceContext.HEADER_NAME, "trace-sale-create")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"saleDate":"%s","customerName":"Tienda Central",
                 "items":[{"grade":"A","units":30,"cartons":1,"unitPrice":"800.00",
                   "allocations":[{"lotId":"%s","quantity":30}]}]}
                """.formatted(farmToday, lotA1)))
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();
    UUID saleId = UUID.fromString(objectMapper.readTree(saleBody).get("id").asText());

    mockMvc.perform(post("/api/v1/farms/{farmId}/sales/{saleId}/void", farmA, saleId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header(TraceContext.HEADER_NAME, "trace-sale-void")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Anulación de prueba\"}"))
        .andExpect(status().isOk());

    // Only OWNER can query audit events; ADMIN and OPERATOR receive 403 logged with traceId;
    // outsider receives 404; DELETE returns 405.
    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(adminA, adminAName))
            .header(TraceContext.HEADER_NAME, "trace-audit-admin-403")
            .param("from", farmToday.toString())
            .param("to", farmToday.toString()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.traceId").value("trace-audit-admin-403"));

    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(operatorA, operatorAName))
            .param("from", farmToday.toString())
            .param("to", farmToday.toString()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerB, ownerBName))
            .param("from", farmToday.toString())
            .param("to", farmToday.toString()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mockMvc.perform(delete("/api/v1/farms/{farmId}/audit-events", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName)))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));

    assertThat(output.getOut())
        .contains("traceId=trace-audit-admin-403", "status=403", "code=FORBIDDEN");

    // Verify all critical actions are queryable for farmA, isolated from farmB.
    String auditJson = mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmA)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", farmToday.toString())
            .param("to", farmToday.toString())
            .param("limit", "50"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    JsonNode auditRoot = objectMapper.readTree(auditJson);
    assertThat(auditRoot.get("nextCursor").isNull()).isTrue();
    JsonNode items = auditRoot.get("items");
    List<String> actions = new ArrayList<>();
    for (JsonNode item : items) {
      assertThat(item.get("id").asText()).isNotBlank();
      assertThat(item.get("actorUsername").asText()).isNotBlank();
      assertThat(item.get("entityType").asText()).isNotBlank();
      assertThat(item.get("traceId").asText()).isNotBlank();
      assertThat(item.get("createdAt").asText()).isNotBlank();
      assertThat(item.get("entityId").asText()).isNotEqualTo(farmB.toString());
      actions.add(item.get("action").asText());
    }
    assertThat(actions).containsExactlyInAnyOrder(
        "FARM_CREATED",
        "FARM_MEMBER_UPDATED",
        "FARM_MEMBER_UPDATED",
        "FARM_UPDATED",
        "DAILY_RECORD_CREATED",
        "POPULATION_DAILY_MORTALITY_RECORDED",
        "POPULATION_EVENT_RECORDED",
        "SALE_CREATED",
        "SALE_VOIDED");
  }

  @Test
  void paginatesDeterministicallyRespectsFarmTimezoneAndRedactsSecrets() throws Exception {
    UUID farmId = UUID.randomUUID();
    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone) VALUES (?, 'Granja Cursor', 'America/Bogota')",
        farmId);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OWNER', true)",
        farmId, ownerA);

    // 2026-11-17 22:30 in America/Bogota == 2026-11-18 03:30:00Z UTC (fixed past date isolated from now()).
    Instant localNightBogota = Instant.parse("2026-11-18T03:30:00Z");
    Instant morningSameDay = Instant.parse("2026-11-17T14:00:00Z");
    Instant tiedTimestamp = Instant.parse("2026-11-17T15:00:00Z");
    UUID lowId = UUID.fromString("10000000-0000-4000-8000-000000000001");
    UUID highId = UUID.fromString("20000000-0000-4000-8000-000000000002");

    insertRawAudit(lowId, farmId, "ACTION_TIE_LOW", "LOT", tiedTimestamp, "t-1");
    insertRawAudit(highId, farmId, "ACTION_TIE_HIGH", "LOT", tiedTimestamp, "t-2");
    insertRawAudit(UUID.randomUUID(), farmId, "ACTION_MORNING", "LOT", morningSameDay, "t-3");
    insertRawAudit(UUID.randomUUID(), farmId, "ACTION_NIGHT", "LOT", localNightBogota, "t-4");

    // Also insert a record via AuditRecorder containing sensitive keys and Bearer token.
    Map<String, Object> unsafeDetail = new LinkedHashMap<>();
    unsafeDetail.put("password", "SecretPass!");
    unsafeDetail.put("token", "eyJhbGciOiJIUzI1NiJ9.payload.sig");
    unsafeDetail.put("reason", "Ajuste autorizado Bearer hidden-token-value");
    unsafeDetail.put("quantity", 12);
    auditRecorder.record(
        farmId,
        new AuthenticatedUser(ownerA, ownerAName),
        "SANITIZED_ACTION",
        "EXPENSE",
        UUID.randomUUID(),
        unsafeDetail);

    // Day-boundary check in America/Bogota for 2026-11-17 returns the 4 historical rows (even 22:30 local = Nov 18 UTC).
    String page1Json = mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", "2026-11-17")
            .param("to", "2026-11-17")
            .param("limit", "2"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    JsonNode page1 = objectMapper.readTree(page1Json);
    assertThat(page1.get("items")).hasSize(2);
    assertThat(page1.get("items").get(0).get("action").asText()).isEqualTo("ACTION_NIGHT");
    assertThat(page1.get("items").get(1).get("action").asText()).isEqualTo("ACTION_TIE_HIGH");
    String cursor1 = page1.get("nextCursor").asText();
    assertThat(cursor1).isNotBlank();

    // Cursor reused with different date range is rejected cleanly.
    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", "2026-11-16")
            .param("to", "2026-11-17")
            .param("cursor", cursor1))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

    String page2Json = mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", "2026-11-17")
            .param("to", "2026-11-17")
            .param("cursor", cursor1)
            .param("limit", "2"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    JsonNode page2 = objectMapper.readTree(page2Json);
    assertThat(page2.get("items")).hasSize(2);
    assertThat(page2.get("items").get(0).get("action").asText()).isEqualTo("ACTION_TIE_LOW");
    assertThat(page2.get("items").get(1).get("action").asText()).isEqualTo("ACTION_MORNING");
    assertThat(page2.get("nextCursor").isNull()).isTrue();

    // On 2026-11-18 in Bogota, ACTION_NIGHT (2026-11-17 22:30 local) is excluded.
    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", "2026-11-18")
            .param("to", "2026-11-18"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());

    // Invalid date range (>366 days) returns 400 INVALID_DATE_RANGE.
    mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", "2025-01-01")
            .param("to", "2026-12-17"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

    // Sanitized action written today contains quantity and redacted text both in DB and GET response, never secrets.
    String todayAuditJson = mockMvc.perform(get("/api/v1/farms/{farmId}/audit-events", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA, ownerAName))
            .param("from", farmToday.toString())
            .param("to", farmToday.toString()))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    assertThat(todayAuditJson)
        .contains("\"action\":\"SANITIZED_ACTION\"")
        .contains("\"quantity\":12")
        .contains("[REDACTED]")
        .doesNotContain("SecretPass!")
        .doesNotContain("eyJhbGciOiJIUzI1NiJ9.payload.sig")
        .doesNotContain("hidden-token-value");

    // Sanitized action written today contains quantity and redacted text, never secrets.
    String storedDetail = jdbcTemplate.queryForObject(
        "SELECT detail::text FROM audit_event WHERE farm_id = ? AND action = 'SANITIZED_ACTION'",
        String.class,
        farmId);
    JsonNode storedNode = objectMapper.readTree(storedDetail);
    assertThat(storedNode.get("quantity").asInt()).isEqualTo(12);
    assertThat(storedNode.get("reason").asText()).contains("[REDACTED]");
    assertThat(storedNode.has("password")).isFalse();
    assertThat(storedNode.has("token")).isFalse();
    assertThat(storedDetail)
        .doesNotContain("SecretPass!")
        .doesNotContain("eyJhbGciOiJIUzI1NiJ9.payload.sig")
        .doesNotContain("hidden-token-value");
  }

  @Test
  void failedLoginTracesByTraceIdWithoutRecordingCredentialsOrAuditEvent(CapturedOutput output)
      throws Exception {
    Integer beforeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class);

    mockMvc.perform(post("/api/v1/auth/login")
            .header(TraceContext.HEADER_NAME, "trace-bad-login-1")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"" + ownerAName + "\",\"password\":\"WrongSecret999!\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").value("trace-bad-login-1"));

    Integer afterCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class);
    assertThat(afterCount).isEqualTo(beforeCount);
    assertThat(output.getOut())
        .contains("traceId=trace-bad-login-1", "status=401", "code=UNAUTHENTICATED")
        .doesNotContain("WrongSecret999!");
  }

  private void insertRawAudit(
      UUID id, UUID farmId, String action, String entityType, Instant createdAt, String traceId) {
    jdbcTemplate.update(
        "INSERT INTO audit_event "
            + "(id, farm_id, actor_user_id, actor_username, action, entity_type, entity_id, trace_id, detail, created_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, '{}'::jsonb, ?)",
        id,
        farmId,
        ownerA,
        ownerAName,
        action,
        entityType,
        UUID.randomUUID(),
        traceId,
        Timestamp.from(createdAt));
  }

  private String bearer(UUID userId, String username) {
    return "Bearer " + jwtTokenService.issueToken(userId, username);
  }

  private static String shortId(UUID id) {
    return id.toString().substring(0, 8);
  }
}
