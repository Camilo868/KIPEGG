package com.kipegg.farm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.common.Role;
import com.kipegg.api.web.TraceContext;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** US-02 integration tests: farm configuration, audit and membership protection. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FarmIntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper mapper;
  @Autowired private JwtTokenService tokens;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @Test
  void createFarmReturnsOwnerConfigurationAndAuditsInTheSameTransaction() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    String body = mvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .header(TraceContext.HEADER_NAME, "trace-farm-create")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", " Granja La Esperanza ", "timezone", "America/Bogota"))))
        .andExpect(status().isCreated())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-farm-create"))
        .andExpect(jsonPath("$.id").isString())
        .andExpect(jsonPath("$.name").value("Granja La Esperanza"))
        .andExpect(jsonPath("$.timezone").value("America/Bogota"))
        .andExpect(jsonPath("$.unitsPerCarton").value(30))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.role").value("OWNER"))
        .andExpect(jsonPath("$.createdAt").isNotEmpty())
        .andReturn().getResponse().getContentAsString();
    UUID farmId = UUID.fromString(mapper.readTree(body).get("id").asText());

    Map<String, Object> membership = jdbc.queryForMap(
        "SELECT role, active FROM farm_user WHERE farm_id = ? AND user_id = ?",
        farmId, owner.id());
    assertThat(membership.get("role")).isEqualTo("OWNER");
    assertThat(membership.get("active")).isEqualTo(true);

    Map<String, Object> audit = jdbc.queryForMap(
        "SELECT actor_user_id, actor_username, action, entity_type, entity_id, trace_id, detail::text AS detail "
            + "FROM audit_event WHERE farm_id = ? AND action = 'FARM_CREATED'",
        farmId);
    assertThat(audit.get("actor_user_id")).isEqualTo(owner.id());
    assertThat(audit.get("actor_username")).isEqualTo(owner.username());
    assertThat(audit.get("entity_type")).isEqualTo("FARM");
    assertThat(audit.get("entity_id")).isEqualTo(farmId);
    assertThat(audit.get("trace_id")).isEqualTo("trace-farm-create");
    JsonNode detail = mapper.readTree(String.valueOf(audit.get("detail")));
    assertThat(detail.get("name").asText()).isEqualTo("Granja La Esperanza");
    assertThat(detail.get("timezone").asText()).isEqualTo("America/Bogota");
    assertThat(detail.get("currency").asText()).isEqualTo("COP");
  }

  @Test
  void createFarmUsesProvidedValuesAndGeneratesUniqueIdentifiers() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    UUID first = createFarm(owner, Map.of(
        "name", "Granja Uno", "timezone", "America/Bogota",
        "unitsPerCarton", 36, "currency", "USD"));
    UUID second = createFarm(owner, Map.of(
        "name", "Granja Dos", "timezone", "Europe/Madrid"));

    assertThat(first).isNotEqualTo(second);
    Map<String, Object> firstRow = jdbc.queryForMap(
        "SELECT name, timezone, units_per_carton, currency FROM farm WHERE id = ?", first);
    assertThat(firstRow.get("timezone")).isEqualTo("America/Bogota");
    assertThat(firstRow.get("units_per_carton")).isEqualTo(36);
    assertThat(firstRow.get("currency")).isEqualTo("USD");
    Map<String, Object> secondRow = jdbc.queryForMap(
        "SELECT timezone, units_per_carton, currency FROM farm WHERE id = ?", second);
    assertThat(secondRow.get("timezone")).isEqualTo("Europe/Madrid");
    assertThat(secondRow.get("units_per_carton")).isEqualTo(30);
    assertThat(secondRow.get("currency")).isEqualTo("COP");
  }

  @Test
  void createFarmValidatesInputWithoutPersistingAnything() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    int membershipsBefore = count(
        "SELECT COUNT(*) FROM farm_user WHERE user_id = ?", owner.id());

    expectValidation("timezone",
        Map.of("name", "Granja", "timezone", "Mars/Olympus"));
    expectValidation("name", Map.of("name", " ", "timezone", "America/Bogota"));
    expectValidation("currency", Map.of(
        "name", "Granja", "timezone", "America/Bogota", "currency", "cop"));
    expectValidation("unitsPerCarton", Map.of(
        "name", "Granja", "timezone", "America/Bogota", "unitsPerCarton", 1001));
    expectValidation("body", Map.of(
        "name", "Granja", "timezone", "America/Bogota", "status", "ACTIVE"));

    mvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    mvc.perform(post("/api/v1/farms")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "Granja", "timezone", "America/Bogota"))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    assertThat(count("SELECT COUNT(*) FROM farm_user WHERE user_id = ?", owner.id()))
        .isEqualTo(membershipsBefore);
    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE actor_user_id = ?", owner.id()))
        .isZero();
  }

  @Test
  void getFarmReturnsRoleAndEnforcesMembershipIsolation() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    TestUser admin = insertUser("admin_" + shortId());
    TestUser operator = insertUser("operator_" + shortId());
    TestUser inactive = insertUser("inactive_" + shortId());
    TestUser stranger = insertUser("stranger_" + shortId());
    UUID farmId = createFarm(owner, Map.of("name", "Granja A", "timezone", "America/Bogota"));
    addMembership(farmId, admin.id(), "ADMIN", true);
    addMembership(farmId, operator.id(), "OPERATOR", true);
    addMembership(farmId, inactive.id(), "OPERATOR", false);

    expectFarm(farmId, owner, "OWNER");
    expectFarm(farmId, admin, "ADMIN");
    expectFarm(farmId, operator, "OPERATOR");

    mvc.perform(get("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(inactive)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mvc.perform(get("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/farms/{farmId}", farmId))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void patchFarmIsOwnerOnlyPartialAndAudited() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    TestUser admin = insertUser("admin_" + shortId());
    TestUser operator = insertUser("operator_" + shortId());
    TestUser stranger = insertUser("stranger_" + shortId());
    UUID farmId = createFarm(owner, Map.of("name", "Granja Original", "timezone", "America/Bogota"));
    addMembership(farmId, admin.id(), "ADMIN", true);
    addMembership(farmId, operator.id(), "OPERATOR", true);
    String createdAt = mapper.readTree(mvc.perform(get("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
        .get("createdAt").asText();

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "No permitido"))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(operator))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "No permitido"))))
        .andExpect(status().isForbidden());
    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(stranger))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "No permitido"))))
        .andExpect(status().isNotFound());

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .header(TraceContext.HEADER_NAME, "trace-farm-update")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "Granja Norte", "timezone", "Europe/Madrid"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Granja Norte"))
        .andExpect(jsonPath("$.timezone").value("Europe/Madrid"))
        .andExpect(jsonPath("$.unitsPerCarton").value(30))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.role").value("OWNER"))
        .andExpect(jsonPath("$.createdAt").value(createdAt));

    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_UPDATED'",
        farmId)).isEqualTo(1);
    Map<String, Object> audit = jdbc.queryForMap(
        "SELECT trace_id, detail::text AS detail FROM audit_event "
            + "WHERE farm_id = ? AND action = 'FARM_UPDATED'", farmId);
    assertThat(audit.get("trace_id")).isEqualTo("trace-farm-update");
    JsonNode changes = mapper.readTree(String.valueOf(audit.get("detail"))).get("changes");
    assertThat(changes.get("name").get("from").asText()).isEqualTo("Granja Original");
    assertThat(changes.get("name").get("to").asText()).isEqualTo("Granja Norte");
    assertThat(changes.get("timezone").get("to").asText()).isEqualTo("Europe/Madrid");

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Granja Norte"));
    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_UPDATED'",
        farmId)).isEqualTo(1);

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("unitsPerCarton", 24))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.unitsPerCarton").value(24));

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("timezone", "No/Existe"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields[0].field").value("timezone"));
    assertThat(jdbc.queryForObject("SELECT timezone FROM farm WHERE id = ?", String.class, farmId))
        .isEqualTo("Europe/Madrid");

    mvc.perform(patch("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("currency", "USD"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
  }

  @Test
  void listMembersIsPaginatedAndRestrictedToOwnerAndAdmin() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    TestUser admin = insertUser("admin_" + shortId());
    TestUser operator = insertUser("operator_" + shortId());
    TestUser inactive = insertUser("inactive_" + shortId());
    TestUser stranger = insertUser("stranger_" + shortId());
    UUID farmId = createFarm(owner, Map.of("name", "Granja Miembros", "timezone", "America/Bogota"));
    addMembership(farmId, admin.id(), "ADMIN", true);
    addMembership(farmId, operator.id(), "OPERATOR", true);
    addMembership(farmId, inactive.id(), "OPERATOR", false);

    String firstPage = mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .param("limit", "2")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.nextCursor").isString())
        .andReturn().getResponse().getContentAsString();
    JsonNode first = mapper.readTree(firstPage);
    String cursor = first.get("nextCursor").asText();

    String secondPage = mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .param("limit", "2")
            .param("cursor", cursor)
            .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.nextCursor").isEmpty())
        .andReturn().getResponse().getContentAsString();
    JsonNode second = mapper.readTree(secondPage);

    Set<UUID> ids = new HashSet<>();
    first.get("items").forEach(item -> ids.add(UUID.fromString(item.get("userId").asText())));
    second.get("items").forEach(item -> ids.add(UUID.fromString(item.get("userId").asText())));
    assertThat(ids).containsExactlyInAnyOrder(owner.id(), admin.id(), operator.id(), inactive.id());
    JsonNode inactiveItem = java.util.stream.StreamSupport.stream(first.get("items").spliterator(), false)
        .filter(item -> item.get("userId").asText().equals(inactive.id().toString()))
        .findFirst()
        .or(() -> java.util.stream.StreamSupport.stream(second.get("items").spliterator(), false)
            .filter(item -> item.get("userId").asText().equals(inactive.id().toString()))
            .findFirst())
        .orElseThrow();
    assertThat(inactiveItem.get("role").asText()).isEqualTo("OPERATOR");
    assertThat(inactiveItem.get("active").asBoolean()).isFalse();
    assertThat(inactiveItem.get("username").asText()).isEqualTo(inactive.username());

    mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(4));
    mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(operator)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/farms/{farmId}/members", farmId)
            .param("cursor", "cursor-invalido")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void setMemberUpsertsRolesAuditsAndProtectsLastActiveOwner() throws Exception {
    TestUser ownerA = insertUser("owner_a_" + shortId());
    TestUser ownerB = insertUser("owner_b_" + shortId());
    TestUser admin = insertUser("admin_" + shortId());
    TestUser stranger = insertUser("stranger_" + shortId());
    UUID farmId = createFarm(ownerA, Map.of("name", "Granja Permisos", "timezone", "America/Bogota"));
    addMembership(farmId, admin.id(), "ADMIN", true);

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerB.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OWNER", "active", true))))
        .andExpect(status().isForbidden());
    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerB.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(stranger))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OWNER", "active", true))))
        .andExpect(status().isNotFound());

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerB.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .header(TraceContext.HEADER_NAME, "trace-member-upsert")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OWNER", "active", true))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(ownerB.id().toString()))
        .andExpect(jsonPath("$.username").value(ownerB.username()))
        .andExpect(jsonPath("$.role").value("OWNER"))
        .andExpect(jsonPath("$.active").value(true));

    assertThat(count("SELECT COUNT(*) FROM farm_user WHERE farm_id = ? AND user_id = ?",
        farmId, ownerB.id())).isEqualTo(1);
    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_MEMBER_UPDATED'",
        farmId)).isEqualTo(1);
    Map<String, Object> audit = jdbc.queryForMap(
        "SELECT actor_user_id, entity_type, entity_id, trace_id, detail::text AS detail "
            + "FROM audit_event WHERE farm_id = ? AND action = 'FARM_MEMBER_UPDATED'", farmId);
    assertThat(audit.get("actor_user_id")).isEqualTo(ownerA.id());
    assertThat(audit.get("entity_type")).isEqualTo("FARM_USER");
    assertThat(audit.get("entity_id")).isEqualTo(ownerB.id());
    assertThat(audit.get("trace_id")).isEqualTo("trace-member-upsert");
    JsonNode detail = mapper.readTree(String.valueOf(audit.get("detail")));
    assertThat(detail.get("role").asText()).isEqualTo("OWNER");
    assertThat(detail.get("active").asBoolean()).isTrue();

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerB.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "ADMIN", "active", true))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("ADMIN"));
    assertThat(jdbc.queryForObject(
        "SELECT role FROM farm_user WHERE farm_id = ? AND user_id = ?",
        String.class, farmId, ownerB.id())).isEqualTo("ADMIN");
    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_MEMBER_UPDATED'",
        farmId)).isEqualTo(2);

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerB.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "ADMIN", "active", true))))
        .andExpect(status().isOk());
    assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_MEMBER_UPDATED'",
        farmId)).isEqualTo(2);

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, UUID.randomUUID())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OPERATOR", "active", true))))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerA.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "SUPER", "active", true))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("role"));
    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, ownerA.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(ownerA))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OWNER"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("active"));
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void lastActiveOwnerConflictRollsBackMembershipAndAudit() throws Exception {
    TestUser owner = insertUser("owner_last_" + shortId());
    TestUser admin = insertUser("admin_last_" + shortId());
    UUID farmId = createFarm(owner, Map.of("name", "Granja Último Dueño", "timezone", "America/Bogota"));
    addMembership(farmId, admin.id(), "ADMIN", true);
    try {
      mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, owner.id())
              .header(HttpHeaders.AUTHORIZATION, bearer(owner))
              .contentType(MediaType.APPLICATION_JSON)
              .content(json(Map.of("role", "ADMIN", "active", true))))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("LAST_ACTIVE_OWNER_REQUIRED"));
      mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, owner.id())
              .header(HttpHeaders.AUTHORIZATION, bearer(owner))
              .contentType(MediaType.APPLICATION_JSON)
              .content(json(Map.of("role", "OWNER", "active", false))))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("LAST_ACTIVE_OWNER_REQUIRED"));

      Map<String, Object> membership = jdbc.queryForMap(
          "SELECT role, active FROM farm_user WHERE farm_id = ? AND user_id = ?",
          farmId, owner.id());
      assertThat(membership.get("role")).isEqualTo("OWNER");
      assertThat(membership.get("active")).isEqualTo(true);
      assertThat(count("SELECT COUNT(*) FROM audit_event WHERE farm_id = ? AND action = 'FARM_MEMBER_UPDATED'",
          farmId)).isZero();
    } finally {
      jdbc.update("DELETE FROM audit_event WHERE farm_id = ?", farmId);
      jdbc.update("DELETE FROM farm_user WHERE farm_id = ?", farmId);
      jdbc.update("DELETE FROM farm WHERE id = ?", farmId);
      jdbc.update("DELETE FROM app_user WHERE id IN (?, ?)", owner.id(), admin.id());
    }
  }

  @Test
  void memberUpsertReturns404ForMissingAccountAndValidatesOnOwner() throws Exception {
    TestUser owner = insertUser("owner_" + shortId());
    UUID farmId = createFarm(owner, Map.of("name", "Granja Validación", "timezone", "America/Bogota"));

    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, UUID.randomUUID())
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OPERATOR", "active", true))))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, owner.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OPERATOR", "active", "sí"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("active"));
    mvc.perform(put("/api/v1/farms/{farmId}/members/{userId}", farmId, owner.id())
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("role", "OPERATOR", "active", true, "extra", "x"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("body"));
  }

  private void expectValidation(String field, Map<String, Object> body) throws Exception {
    TestUser owner = insertUser("validation_" + shortId());
    mvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(body)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(jsonPath("$.fields[0].field").value(field));
  }

  private void expectFarm(UUID farmId, TestUser user, String role) throws Exception {
    mvc.perform(get("/api/v1/farms/{farmId}", farmId)
            .header(HttpHeaders.AUTHORIZATION, bearer(user)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(farmId.toString()))
        .andExpect(jsonPath("$.role").value(role))
        .andExpect(jsonPath("$.unitsPerCarton").value(30))
        .andExpect(jsonPath("$.currency").value("COP"));
  }

  private UUID createFarm(TestUser owner, Map<String, Object> body) throws Exception {
    String response = mvc.perform(post("/api/v1/farms")
            .header(HttpHeaders.AUTHORIZATION, bearer(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(body)))
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();
    return UUID.fromString(mapper.readTree(response).get("id").asText());
  }

  private TestUser insertUser(String username) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, 'not-used-in-farm-tests')",
        id, username);
    return new TestUser(id, username);
  }

  private void addMembership(UUID farmId, UUID userId, String role, boolean active) {
    jdbc.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, ?, ?) "
            + "ON CONFLICT (farm_id, user_id) DO UPDATE SET role = EXCLUDED.role, active = EXCLUDED.active",
        farmId, userId, role, active);
  }

  private String bearer(TestUser user) {
    return "Bearer " + tokens.issueToken(user.id(), user.username());
  }

  private String json(Map<String, Object> body) throws Exception {
    return mapper.writeValueAsString(body);
  }

  private int count(String sql, Object... args) {
    Integer value = jdbc.queryForObject(sql, Integer.class, args);
    return value == null ? 0 : value;
  }

  private static String shortId() {
    return UUID.randomUUID().toString().substring(0, 8);
  }

  private record TestUser(UUID id, String username) {}
}
