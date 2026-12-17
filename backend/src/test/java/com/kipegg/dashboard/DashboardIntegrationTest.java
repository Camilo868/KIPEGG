package com.kipegg.dashboard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.security.JwtTokenService;
import com.kipegg.support.TestPostgresProperties;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardIntegrationTest {
  private static final LocalDate DAY = LocalDate.of(2026, 1, 10);
  private static final String TEST_PASSWORD = "test-dashboard-access";
  private final UUID farm = UUID.randomUUID();
  private final UUID otherFarm = UUID.randomUUID();
  private final UUID lot = UUID.randomUUID();
  private final UUID otherLot = UUID.randomUUID();
  private final UUID owner = UUID.randomUUID();
  private final UUID admin = UUID.randomUUID();
  private final UUID operator = UUID.randomUUID();
  private final String username = "dashboard_" + owner;

  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired JwtTokenService tokens;
  @Autowired PasswordEncoder passwords;
  @Autowired ObjectMapper mapper;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @BeforeEach
  void scenario() {
    jdbc.update("INSERT INTO farm(id, name) VALUES (?, 'Granja tablero'), (?, 'Granja ajena')", farm, otherFarm);
    user(owner, username, "OWNER");
    user(admin, "admin_" + admin, "ADMIN");
    user(operator, "operator_" + operator, "OPERATOR");
    insertLot(farm, lot, 500, 499);
    insertLot(otherFarm, otherLot, 200, 199);
    insertDay(lot, 410, 7);
    insertDay(otherLot, 210, 10);
    insertSale(farm, lot, 30);
    jdbc.update("""
        INSERT INTO expense(farm_id, lot_id, expense_date, category, amount, description)
        VALUES (?, ?, ?, 'FEED', 20000, 'Alimento'), (?, NULL, ?, 'OTHER', 1000, 'Granja')
        """, farm, lot, DAY, farm, DAY);
  }

  @Test
  void loginAndScopedSelectorsFeedTheDashboard() throws Exception {
    String response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .header("Origin", "http://127.0.0.1:5173")
            .content(mapper.writeValueAsString(new SessionInput(username, TEST_PASSWORD))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5173"))
        .andReturn().getResponse().getContentAsString();
    String bearer = "Bearer " + mapper.readTree(response).get("accessToken").asText();

    mvc.perform(get("/api/v1/farms").header("Authorization", bearer))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(farm.toString()));
    mvc.perform(get("/api/v1/farms/{id}/lots", farm).header("Authorization", bearer))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(lot.toString()));
    mvc.perform(get("/api/v1/farms/{id}/lots", otherFarm).header("Authorization", bearer))
        .andExpect(status().isNotFound());

    var request = dashboard(farm, DAY).param("lotId", lot.toString()).header("Authorization", bearer);
    mvc.perform(request).andExpect(status().isOk())
        .andExpect(jsonPath("$.from").value(DAY.toString()))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.eggsTotal").value(410))
        .andExpect(jsonPath("$.goodEggs").value(403))
        .andExpect(jsonPath("$.feedKg").value("42.5000"))
        .andExpect(jsonPath("$.birdDays").value(500))
        .andExpect(jsonPath("$.liveBirds").value(499))
        .andExpect(jsonPath("$.availableEggs").value(373))
        .andExpect(jsonPath("$.layingRatePct").value("82.0000"))
        .andExpect(jsonPath("$.mortalityRatePct").value("0.2000"))
        .andExpect(jsonPath("$.feedKgPerGoodEgg").value("0.1055"))
        .andExpect(jsonPath("$.revenue").value("24000.00"))
        .andExpect(jsonPath("$.expenses").value("20000.00"))
        .andExpect(jsonPath("$.margin").value("4000.00"))
        .andExpect(jsonPath("$.warnings[0]").value("UNASSIGNED_FARM_EXPENSES"));
  }

  @Test
  void hidesUnreliableRatesAndInventoryButKeepsFinancialTotals() throws Exception {
    insertSale(farm, null, 1);
    mvc.perform(dashboard(farm, DAY.plusDays(1)).header("Authorization", bearer(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.layingRatePct").doesNotExist())
        .andExpect(jsonPath("$.availableEggs").doesNotExist())
        .andExpect(jsonPath("$.liveBirds").value(499))
        .andExpect(jsonPath("$.expenses").value("21000.00"))
        .andExpect(jsonPath("$.warnings[0]").value("MISSING_DAILY_RECORDS"))
        .andExpect(jsonPath("$.warnings[1]").value("LEGACY_UNALLOCATED"));
  }

  @Test
  void enforcesRolesFarmIsolationAndDateRange() throws Exception {
    mvc.perform(dashboard(farm, DAY)).andExpect(status().isUnauthorized());
    mvc.perform(dashboard(farm, DAY).header("Authorization", bearer(operator)))
        .andExpect(status().isForbidden());
    mvc.perform(dashboard(otherFarm, DAY).header("Authorization", bearer(owner)))
        .andExpect(status().isNotFound());
    mvc.perform(dashboard(farm, DAY).param("lotId", otherLot.toString()).header("Authorization", bearer(owner)))
        .andExpect(status().isNotFound());
    mvc.perform(dashboard(farm, DAY.minusDays(1)).header("Authorization", bearer(owner)))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
  }

  @Test
  void comparesHistoricalPeriodsUsingTheDashboardRulesAndDefaultLot() throws Exception {
    LocalDate nextDay = DAY.plusDays(1);
    insertDay(lot, nextDay, 50, 0, 0);

    mvc.perform(comparison(farm, nextDay, nextDay).param("lotId", lot.toString())
            .header("Authorization", bearer(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.generatedAt").isString())
        .andExpect(jsonPath("$.baseline.lotId").value(lot.toString()))
        .andExpect(jsonPath("$.baseline.from").value(DAY.toString()))
        .andExpect(jsonPath("$.baseline.layingRatePct").value("82.0000"))
        .andExpect(jsonPath("$.baseline.mortalityRatePct").value("0.2000"))
        .andExpect(jsonPath("$.baseline.feedKgPerGoodEgg").value("0.1055"))
        .andExpect(jsonPath("$.baseline.revenue").value("24000.00"))
        .andExpect(jsonPath("$.baseline.expenses").value("20000.00"))
        .andExpect(jsonPath("$.baseline.margin").value("4000.00"))
        .andExpect(jsonPath("$.comparison.from").value(nextDay.toString()))
        .andExpect(jsonPath("$.comparison.to").value(nextDay.toString()))
        .andExpect(jsonPath("$.comparison.lotId").value(lot.toString()))
        .andExpect(jsonPath("$.comparison.eggsTotal").value(50))
        .andExpect(jsonPath("$.comparison.layingRatePct").value("10.0200"))
        .andExpect(jsonPath("$.comparison.mortalityRatePct").value("0.0000"))
        .andExpect(jsonPath("$.comparison.availableEggs").value(423))
        .andExpect(jsonPath("$.comparison.margin").value("0.00"));
  }

  @Test
  void comparesTwoLotsWithinTheFarmAndKeepsEachCoverageSeparate() throws Exception {
    UUID secondLot = UUID.randomUUID();
    jdbc.update("""
        INSERT INTO lot(id, farm_id, code, entry_date, initial_birds, current_birds)
        VALUES (?, ?, 'LOTE-B', ?, 100, 100)
        """, secondLot, farm, DAY);

    mvc.perform(comparison(farm, DAY, DAY).param("lotId", lot.toString())
            .param("compareLotId", secondLot.toString()).header("Authorization", bearer(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.baseline.layingRatePct").value("82.0000"))
        .andExpect(jsonPath("$.comparison.lotId").value(secondLot.toString()))
        .andExpect(jsonPath("$.comparison.eggsTotal").value(0))
        .andExpect(jsonPath("$.comparison.layingRatePct").doesNotExist())
        .andExpect(jsonPath("$.comparison.warnings[0]").value("MISSING_DAILY_RECORDS"));
  }

  @Test
  void rejectsUnauthorizedReportsForeignComparisonLotsAndInvalidRanges() throws Exception {
    mvc.perform(comparison(farm, DAY, DAY)).andExpect(status().isUnauthorized());
    mvc.perform(comparison(farm, DAY, DAY).header("Authorization", bearer(operator)))
        .andExpect(status().isForbidden());
    mvc.perform(comparison(farm, DAY, DAY).param("compareLotId", otherLot.toString())
            .header("Authorization", bearer(owner)))
        .andExpect(status().isNotFound());
    mvc.perform(comparison(farm, DAY.plusDays(1), DAY).header("Authorization", bearer(owner)))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
  }

  private MockHttpServletRequestBuilder dashboard(UUID farmId, LocalDate to) {
    return get("/api/v1/farms/{id}/dashboard", farmId)
        .param("from", DAY.toString()).param("to", to.toString());
  }

  private MockHttpServletRequestBuilder comparison(UUID farmId, LocalDate from, LocalDate to) {
    return get("/api/v1/farms/{id}/reports/comparison", farmId)
        .param("from", DAY.toString()).param("to", DAY.toString())
        .param("compareFrom", from.toString()).param("compareTo", to.toString());
  }

  private String bearer(UUID userId) {
    return "Bearer " + tokens.issueToken(userId, "dashboard-user");
  }

  private void user(UUID id, String login, String role) {
    jdbc.update("INSERT INTO app_user(id, username, password_hash) VALUES (?, ?, ?)",
        id, login, passwords.encode(TEST_PASSWORD));
    jdbc.update("INSERT INTO farm_user(farm_id, user_id, role) VALUES (?, ?, ?)", farm, id, role);
  }

  private void insertLot(UUID farmId, UUID lotId, int initial, int current) {
    jdbc.update("""
        INSERT INTO lot(id, farm_id, code, entry_date, initial_birds, current_birds)
        VALUES (?, ?, 'LOTE-A', ?, ?, ?)
        """, lotId, farmId, DAY, initial, current);
  }

  private void insertDay(UUID lotId, int eggs, int cracked) {
    insertDay(lotId, DAY, eggs, cracked, 1);
  }

  private void insertDay(UUID lotId, LocalDate date, int eggs, int cracked, int mortality) {
    UUID id = UUID.randomUUID();
    jdbc.update("""
        INSERT INTO daily_record(id, lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality)
        VALUES (?, ?, ?, 42.50, ?, ?, ?)
        """, id, lotId, date, eggs, cracked, mortality);
    jdbc.update("INSERT INTO egg_grade(daily_record_id, grade, quantity) VALUES (?, 'A', ?)",
        id, eggs - cracked);
    if (mortality > 0) {
      jdbc.update("""
          INSERT INTO population_event(lot_id, event_date, event_type, quantity, daily_record_id)
          VALUES (?, ?, 'MORTALITY', ?, ?)
          """, lotId, date, mortality, id);
    }
  }

  private void insertSale(UUID farmId, UUID lotId, int units) {
    UUID sale = UUID.randomUUID();
    UUID item = UUID.randomUUID();
    jdbc.update("INSERT INTO sale(id, farm_id, sale_date, customer_name, total_amount) VALUES (?, ?, ?, 'Prueba', ?)",
        sale, farmId, DAY, 800 * units);
    jdbc.update("""
        INSERT INTO sale_item(id, sale_id, grade, cartons, units, unit_price, units_per_carton)
        VALUES (?, ?, 'A', 0, ?, 800, 30)
        """, item, sale, units);
    if (lotId != null) {
      jdbc.update("INSERT INTO sale_allocation(sale_item_id, sale_id, farm_id, lot_id, quantity) VALUES (?, ?, ?, ?, ?)",
          item, sale, farmId, lotId, units);
    }
  }

  private record SessionInput(String username, String password) {}
}
