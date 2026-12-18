package com.kipegg.expenses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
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

/** PostgreSQL integration coverage for US-09 expense rules, audit, idempotency, and pagination. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExpenseIntegrationTest {

  private static final ZoneId FARM_ZONE = ZoneId.of("America/Bogota");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JwtTokenService jwtTokenService;
  @Autowired private ObjectMapper objectMapper;

  private UUID farmA;
  private UUID farmB;
  private UUID ownerA;
  private UUID adminA;
  private UUID operatorA;
  private UUID ownerB;
  private UUID lotA;
  private UUID lotB;
  private String ownerAName;
  private String adminAName;
  private String operatorAName;
  private String ownerBName;
  private LocalDate today;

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
    lotA = UUID.randomUUID();
    lotB = UUID.randomUUID();
    ownerAName = username("exp_owner", ownerA);
    adminAName = username("exp_admin", adminA);
    operatorAName = username("exp_operator", operatorA);
    ownerBName = username("exp_ownerb", ownerB);
    today = LocalDate.now(FARM_ZONE);

    insertFarm(farmA, "Granja gastos A");
    insertFarm(farmB, "Granja gastos B");
    insertMembership(ownerA, ownerAName, farmA, "OWNER");
    insertMembership(adminA, adminAName, farmA, "ADMIN");
    insertMembership(operatorA, operatorAName, farmA, "OPERATOR");
    insertMembership(ownerB, ownerBName, farmB, "OWNER");
    insertLot(lotA, farmA, "EXP-A");
    insertLot(lotB, farmB, "EXP-B");
  }

  @Test
  void createsExpensesReplaysIdempotentlyAndListsWithLotFilterAndCursor() throws Exception {
    String ownerToken = token(ownerA, ownerAName);
    UUID createKey = UUID.randomUUID();
    String lotExpense = input(today, "FEED", lotA, "45.70", "Alimento lote A");

    MvcResult created = mockMvc.perform(post(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", createKey)
            .contentType(MediaType.APPLICATION_JSON).content(lotExpense))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.lotId").value(lotA.toString()))
        .andReturn();
    String createdBody = created.getResponse().getContentAsString();
    UUID expenseId = UUID.fromString(objectMapper.readTree(createdBody).get("id").asText());

    String replayBody = mockMvc.perform(post(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", createKey)
            .contentType(MediaType.APPLICATION_JSON).content(lotExpense))
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();
    assertThat(replayBody).isEqualTo(createdBody);

    mockMvc.perform(post(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", createKey)
            .contentType(MediaType.APPLICATION_JSON)
            .content(input(today, "FEED", lotA, "46.70", "Contenido distinto")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

    mockMvc.perform(post(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON)
            .content(input(today.minusDays(1), "TRANSPORT", null, "12.00", "Transporte general")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.lotId").value(org.hamcrest.Matchers.nullValue()));

    assertThat(jdbcTemplate.queryForObject(
        "SELECT count(*) FROM expense WHERE farm_id = ?", Integer.class, farmA)).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
        "SELECT action FROM audit_event WHERE farm_id = ? AND entity_id = ?",
        String.class, farmA, expenseId)).isEqualTo("EXPENSE_CREATED");

    MvcResult firstPage = mockMvc.perform(get(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("from", today.minusDays(2).toString()).param("to", today.toString())
            .param("limit", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(expenseId.toString()))
        .andExpect(jsonPath("$.nextCursor").isNotEmpty())
        .andReturn();
    String cursor = objectMapper.readTree(firstPage.getResponse().getContentAsString())
        .get("nextCursor").asText();
    mockMvc.perform(get(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("from", today.minusDays(2).toString()).param("to", today.toString())
            .param("limit", "1").param("cursor", cursor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].lotId").value(org.hamcrest.Matchers.nullValue()))
        .andExpect(jsonPath("$.nextCursor").value(org.hamcrest.Matchers.nullValue()));
    mockMvc.perform(get(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("from", today.minusDays(2).toString()).param("to", today.toString())
            .param("lotId", lotA.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(expenseId.toString()));
  }

  @Test
  void updatesActiveExpenseAndOwnerCanVoidItWithAuditTrail() throws Exception {
    String ownerToken = token(ownerA, ownerAName);
    UUID expenseId = create(ownerToken, UUID.randomUUID(),
        input(today, "FEED", lotA, "125.00", "Compra inicial"));

    mockMvc.perform(patch(path(farmA) + "/" + expenseId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(adminA, adminAName))
            .contentType(MediaType.APPLICATION_JSON)
            .content(input(today, "MEDICATION", null, "130.25", "Medicamento corregido")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category").value("MEDICATION"))
        .andExpect(jsonPath("$.amount").value("130.25"))
        .andExpect(jsonPath("$.lotId").value(org.hamcrest.Matchers.nullValue()));
    assertThat(jdbcTemplate.queryForObject(
        "SELECT count(*) FROM audit_event WHERE farm_id = ? AND entity_id = ? AND action = ?",
        Integer.class, farmA, expenseId, "EXPENSE_UPDATED")).isEqualTo(1);

    UUID voidKey = UUID.randomUUID();
    String voidBody = "{\"reason\":\"Factura duplicada\"}";
    MvcResult voided = mockMvc.perform(post(path(farmA) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", voidKey)
            .contentType(MediaType.APPLICATION_JSON).content(voidBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("VOIDED"))
        .andExpect(jsonPath("$.voidedAt").isNotEmpty())
        .andReturn();
    String voidedJson = voided.getResponse().getContentAsString();
    mockMvc.perform(post(path(farmA) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", voidKey)
            .contentType(MediaType.APPLICATION_JSON).content(voidBody))
        .andExpect(status().isOk())
        .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo(voidedJson));
    assertThat(jdbcTemplate.queryForObject(
        "SELECT void_reason FROM expense WHERE farm_id = ? AND id = ?", String.class, farmA, expenseId))
        .isEqualTo("Factura duplicada");
    assertThat(jdbcTemplate.queryForObject(
        "SELECT count(*) FROM audit_event WHERE farm_id = ? AND entity_id = ? AND action = ?",
        Integer.class, farmA, expenseId, "EXPENSE_VOIDED")).isEqualTo(1);

    mockMvc.perform(patch(path(farmA) + "/" + expenseId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content(input(today, "OTHER", null, "1.00", "Intento de edición")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EXPENSE_ALREADY_VOIDED"));
    mockMvc.perform(post(path(farmA) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON).content(voidBody))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EXPENSE_ALREADY_VOIDED"));
  }

  @Test
  void enforcesFarmRolesDateAmountAndLotIsolation() throws Exception {
    String ownerToken = token(ownerA, ownerAName);
    String operatorToken = token(operatorA, operatorAName);
    String valid = input(today, "OTHER", null, "10.00", "Varios");

    mockMvc.perform(post(path(farmA)).header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorToken)
            .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
            .content(valid))
        .andExpect(status().isForbidden());
    mockMvc.perform(post(path(farmA)).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
            .content(input(today.plusDays(1), "OTHER", null, "10.00", "Fecha futura")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("expenseDate"));
    mockMvc.perform(post(path(farmA)).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
            .content(input(today, "OTHER", null, "0.00", "Importe cero")))
        .andExpect(status().isUnprocessableEntity());
    mockMvc.perform(post(path(farmA)).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
            .content(input(today, "OTHER", lotB, "10.00", "Lote ajeno")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(path(farmA)).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
            .param("from", today.minusDays(1).toString()).param("to", today.toString())
            .param("lotId", lotB.toString()))
        .andExpect(status().isNotFound());

    UUID expenseId = create(ownerToken, UUID.randomUUID(), valid);
    mockMvc.perform(post(path(farmA) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(adminA, adminAName))
            .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"No autorizado\"}"))
        .andExpect(status().isForbidden());
  }

  private UUID create(String bearerToken, UUID key, String body) throws Exception {
    MvcResult result = mockMvc.perform(post(path(farmA))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated()).andReturn();
    JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
    return UUID.fromString(json.get("id").asText());
  }

  private static String path(UUID farmId) {
    return "/api/v1/farms/" + farmId + "/expenses";
  }

  private static String input(LocalDate date, String category, UUID lotId, String amount, String description) {
    String lotField = lotId == null ? "" : "\"lotId\":\"" + lotId + "\",";
    return "{\"expenseDate\":\"" + date + "\",\"category\":\"" + category + "\","
        + lotField + "\"amount\":\"" + amount + "\",\"description\":\"" + description + "\"}";
  }

  private String token(UUID userId, String username) {
    return jwtTokenService.issueToken(userId, username);
  }

  private void insertFarm(UUID farmId, String name) {
    jdbcTemplate.update(
        "INSERT INTO farm (id, name, timezone, currency) VALUES (?, ?, 'America/Bogota', 'COP')",
        farmId, name);
  }

  private void insertMembership(UUID userId, String username, UUID farmId, String role) {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, 'not-used')",
        userId, username);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, ?, true)",
        farmId, userId, role);
  }

  private void insertLot(UUID lotId, UUID farmId, String code) {
    jdbcTemplate.update(
        "INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds) "
            + "VALUES (?, ?, ?, ?, 100, 100)",
        lotId, farmId, code, Date.valueOf(today.minusDays(10)));
  }

  private static String username(String prefix, UUID userId) {
    return prefix + "_" + userId.toString().substring(0, 8);
  }
}
