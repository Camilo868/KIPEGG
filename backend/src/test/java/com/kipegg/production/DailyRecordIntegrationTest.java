package com.kipegg.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.error.ApiException;
import com.kipegg.population.PopulationAuditRecorder;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class DailyRecordIntegrationTest {
  private static final String PATH = "/api/v1/farms/{farm}/lots/{lot}/daily-records";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @Autowired JdbcTemplate db;
  @Autowired JwtTokenService tokens;
  @MockitoSpyBean PopulationAuditRecorder audit;

  private final UUID farm = UUID.randomUUID();
  private final UUID lot = UUID.randomUUID();
  private final UUID user = UUID.randomUUID();
  private final UUID key = UUID.randomUUID();
  private final LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
  private final String body = """
      {"recordDate":"%s","feedKg":"42.50","eggsTotal":410,"crackedEggs":7,"mortality":1,
       "grades":[{"grade":"A","quantity":120},{"grade":"AA","quantity":180},{"grade":"AAA","quantity":103}]}
      """.formatted(today);
  private String bearer;

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @BeforeEach
  void setup() {
    db.update("INSERT INTO farm (id,name,timezone) VALUES (?, 'Test US-06','America/Bogota')", farm);
    db.update("INSERT INTO app_user (id,username,password_hash) VALUES (?,?,'test')", user, user.toString());
    db.update("INSERT INTO farm_user (farm_id,user_id,role,active) VALUES (?,?,'OPERATOR',true)", farm, user);
    db.update("""
        INSERT INTO lot (id,farm_id,code,entry_date,initial_birds,current_birds)
        VALUES (?,?,'LOT-A1',?,500,500)
        """, lot, farm, today.minusDays(5));
    bearer = "Bearer " + tokens.issueToken(user, user.toString());
  }

  // Real commits allow parallel HTTP requests to observe one another.
  @AfterEach
  void cleanup() {
    db.update("DELETE FROM audit_event WHERE farm_id=?", farm);
    db.update("DELETE FROM api_idempotency WHERE farm_id=?", farm);
    db.update("DELETE FROM population_event WHERE lot_id=?", lot);
    db.update("DELETE FROM daily_record WHERE lot_id=?", lot);
    db.update("DELETE FROM lot WHERE id=?", lot);
    db.update("DELETE FROM farm_user WHERE farm_id=?", farm);
    db.update("DELETE FROM farm WHERE id=?", farm);
    db.update("DELETE FROM app_user WHERE id=?", user);
  }

  private ResultActions send(UUID requestKey, String json) throws Exception {
    return mvc.perform(post(PATH, farm, lot).header("Authorization", bearer)
        .header("Idempotency-Key", requestKey).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private int count(String sql, UUID id) {
    return db.queryForObject(sql, Integer.class, id);
  }

  private void verifyState(int records, int events, int eggs) {
    assertThat(count("SELECT count(*) FROM daily_record WHERE lot_id=?", lot)).isEqualTo(records);
    assertThat(count("SELECT count(*) FROM population_event WHERE lot_id=?", lot)).isEqualTo(events);
    assertThat(count("SELECT current_birds FROM lot WHERE id=?", lot)).isEqualTo(500 - events);
    assertThat(count("SELECT count(*) FROM api_idempotency WHERE farm_id=?", farm)).isEqualTo(records);
    assertThat(count("SELECT count(*) FROM audit_event WHERE farm_id=?", farm)).isEqualTo(records + events);
    assertThat(count("""
        SELECT coalesce(sum(g.quantity),0) FROM egg_grade g
        JOIN daily_record d ON d.id=g.daily_record_id WHERE d.lot_id=?
        """, lot)).isEqualTo(eggs);
  }

  @Test
  void createsAndReplaysWithoutDuplicatingMortality() throws Exception {
    String first = send(key, body).andExpect(status().isCreated())
        .andExpect(jsonPath("$.goodEggs").value(403))
        .andExpect(jsonPath("$.feedKg").value("42.50"))
        .andExpect(jsonPath("$.lotId").value(lot.toString()))
        .andExpect(jsonPath("$.createdBy").value(user.toString()))
        .andExpect(jsonPath("$.createdAt").isNotEmpty())
        .andExpect(jsonPath("$.notes").hasJsonPath())
        .andReturn().getResponse().getContentAsString();
    JsonNode result = mapper.readTree(first);
    assertThat(count("SELECT count(*) FROM population_event WHERE daily_record_id=? AND quantity=1",
        UUID.fromString(result.get("id").asText()))).isOne();
    String reordered = body.replace("\"eggsTotal\":410,\"crackedEggs\":7", "\"crackedEggs\":7,\"eggsTotal\":410");
    String retry = send(key, reordered).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    assertThat(mapper.readTree(retry)).isEqualTo(result);
    mvc.perform(post(PATH, farm, UUID.randomUUID()).header("Authorization", bearer)
        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    send(key, body.replace("42.50", "42.51")).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    send(UUID.randomUUID(), body).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DAILY_RECORD_EXISTS"));
    db.update("UPDATE farm_user SET active=false WHERE farm_id=?", farm);
    send(key, body).andExpect(status().isNotFound());
    verifyState(1, 1, 403);
  }

  @ParameterizedTest
  @ValueSource(strings = {"OWNER","ADMIN","OPERATOR"})
  void completesUnclassifiedAndSkipsZeroMortality(String role) throws Exception {
    db.update("UPDATE farm_user SET role=? WHERE farm_id=?", role, farm);
    String input = body.replace("103", "100").replace("\"mortality\":1", "\"mortality\":0");
    send(key, input).andExpect(status().isCreated())
        .andExpect(jsonPath("$.grades[3].grade").value("UNCLASSIFIED"))
        .andExpect(jsonPath("$.grades[3].quantity").value(3));
    verifyState(1, 0, 403);
  }

  @Test
  void rejectsInvalidFieldsWithTraceAndNoSideEffects() throws Exception {
    for (String input : List.of(body.replace("410", "6"), body.replace("103", "104"),
        body.replace("42.50", "-1.00"), body.replace("410", "-1"),
        body.replace("410", "2147483648"), body.replace("410", "410.2"),
        body.replace("\"42.50\"", "42.50"), body.replace(today.toString(), today.plusDays(2).toString()),
        body.replace(today.toString(), today.minusDays(6).toString()))) {
      send(key, input).andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
          .andExpect(jsonPath("$.message").isNotEmpty())
          .andExpect(jsonPath("$.traceId").isNotEmpty())
          .andExpect(jsonPath("$.fields[0].field").isNotEmpty());
    }
    send(key, body.replace("\"mortality\":1", "\"mortality\":501"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("mortality"));
    verifyState(0, 0, 0);
    send(key, body).andExpect(status().isCreated());
  }

  @Test
  void requiresSessionKeyAndAccessibleActiveLot() throws Exception {
    mvc.perform(post(PATH, farm, lot).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(post(PATH, farm, lot).header("Authorization", bearer)
        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    mvc.perform(post(PATH, farm, lot).header("Authorization", bearer)
        .header("Idempotency-Key", "1-1-1-1-1").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest());
    send(key, "{").andExpect(status().isBadRequest());
    mvc.perform(post(PATH, farm, UUID.randomUUID()).header("Authorization", bearer)
        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isNotFound());
    db.update("UPDATE lot SET status='CLOSED', closed_at=now() WHERE id=?", lot);
    send(key, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LOT_CLOSED"));
    verifyState(0, 0, 0);
  }

  @Test
  void consumesLastBirdOnceAndRejectsAnotherDayWithoutPartialRecords() throws Exception {
    String lastBirds = body.replace("\"mortality\":1", "\"mortality\":500");
    send(key, lastBirds).andExpect(status().isCreated());
    send(key, lastBirds).andExpect(status().isCreated());
    send(UUID.randomUUID(), lastBirds).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DAILY_RECORD_EXISTS"));
    send(UUID.randomUUID(), body.replace(today.toString(), today.minusDays(1).toString()))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("mortality"));
    assertThat(count("SELECT current_birds FROM lot WHERE id=?", lot)).isZero();
    assertThat(count("SELECT count(*) FROM daily_record WHERE lot_id=?", lot)).isOne();
    assertThat(count("SELECT count(*) FROM api_idempotency WHERE farm_id=?", farm)).isOne();
    assertThat(count("SELECT count(*) FROM population_event WHERE lot_id=?", lot)).isOne();
  }

  @Test
  void rollsBackProductionAndPopulationWhenFinalAuditFails() throws Exception {
    doThrow(ApiException.serviceUnavailable("Fallo de auditoría simulado"))
        .when(audit).record(eq(farm), any(), eq("DAILY_RECORD_CREATED"), any(), any(), any());
    send(key, body).andExpect(status().isServiceUnavailable());
    verifyState(0, 0, 0);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void concurrentRequestsAffectProductionOnlyOnce(boolean sameKey) throws Exception {
    var barrier = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results = List.of(key, sameKey ? key : UUID.randomUUID()).stream()
          .map(k -> pool.submit(() -> {
            barrier.await(5, TimeUnit.SECONDS);
            return send(k, body).andReturn().getResponse();
          })).toList();
      MockHttpServletResponse first = results.getFirst().get(15, TimeUnit.SECONDS);
      MockHttpServletResponse second = results.getLast().get(15, TimeUnit.SECONDS);
      assertThat(List.of(first.getStatus(), second.getStatus()))
          .containsExactlyInAnyOrder(201, sameKey ? 201 : 409);
      if (sameKey) {
        assertThat(mapper.readTree(first.getContentAsString()))
            .isEqualTo(mapper.readTree(second.getContentAsString()));
      }
    }
    verifyState(1, 1, 403);
  }
}
