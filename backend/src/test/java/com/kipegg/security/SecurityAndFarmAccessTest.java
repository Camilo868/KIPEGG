package com.kipegg.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.web.TraceContext;
import com.kipegg.support.TestPostgresProperties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Integration tests for stateless JWT security, CORS, password hashing, and farm RBAC. */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndFarmAccessTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JwtTokenService jwtTokenService;

  @Autowired
  private PasswordEncoder passwordEncoder;

  @Autowired
  private FarmAccessService farmAccessService;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @Test
  void healthIsPublicAndAllowsConfiguredCorsPreflight() throws Exception {
    mockMvc.perform(get("/api/v1/health").header(HttpHeaders.ORIGIN, "http://localhost:5173"))
        .andExpect(status().isOk())
        .andExpect(header().exists(TraceContext.HEADER_NAME))
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
        .andExpect(jsonPath("$.status").value("ok"));

    mockMvc.perform(options("/api/v1/health")
            .header(HttpHeaders.ORIGIN, "http://localhost:5173")
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Idempotency-Key"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
  }

  @Test
  void protectedRoutesRejectMissingOrInvalidJwtWith401Unauthenticated() throws Exception {
    UUID farmId = UUID.randomUUID();

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/lots")
            .header(TraceContext.HEADER_NAME, "trace-unauth-1"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-unauth-1"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").value("trace-unauth-1"));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/lots")
            .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void issuedJwtPassesAuthenticationAndDecodesIdentity() throws Exception {
    UUID userId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(userId, "owner_a");

    Jwt decoded = jwtTokenService.decode(token);
    AuthenticatedUser user = AuthenticatedUser.fromJwt(decoded);
    assertThat(user.userId()).isEqualTo(userId);
    assertThat(user.username()).isEqualTo("owner_a");

    mockMvc.perform(get("/api/v1/nonexistent-route")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header(TraceContext.HEADER_NAME, "trace-auth-1"))
        .andExpect(status().isNotFound())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-auth-1"))
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.traceId").value("trace-auth-1"));
  }

  @Test
  @Transactional
  void farmAccessEnforcesIsolationRolesAndBcryptCompatibility() {
    UUID farmA = UUID.randomUUID();
    UUID farmB = UUID.randomUUID();
    UUID ownerA = UUID.randomUUID();
    UUID operatorA = UUID.randomUUID();
    UUID ownerB = UUID.randomUUID();
    UUID inactiveUser = UUID.randomUUID();

    jdbcTemplate.update("INSERT INTO farm (id, name) VALUES (?, ?)", farmA, "Test Farm A");
    jdbcTemplate.update("INSERT INTO farm (id, name) VALUES (?, ?)", farmB, "Test Farm B");

    insertUserWithPgcryptPassword(ownerA, "test_owner_a_" + ownerA);
    insertUserWithPgcryptPassword(operatorA, "test_operator_a_" + operatorA);
    insertUserWithPgcryptPassword(ownerB, "test_owner_b_" + ownerB);
    insertUserWithPgcryptPassword(inactiveUser, "test_inactive_" + inactiveUser);

    String storedHash = jdbcTemplate.queryForObject(
        "SELECT password_hash FROM app_user WHERE id = ?", String.class, ownerA);
    assertThat(passwordEncoder.matches("KipEggDev123!", storedHash)).isTrue();

    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OWNER', true)",
        farmA, ownerA);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OPERATOR', true)",
        farmA, operatorA);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OWNER', true)",
        farmB, ownerB);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OPERATOR', false)",
        farmA, inactiveUser);

    FarmMembership membership = farmAccessService.requireRole(farmA, ownerA, Role.OWNER, Role.ADMIN);
    assertThat(membership).isEqualTo(new FarmMembership(farmA, ownerA, Role.OWNER));

    assertThatThrownBy(() -> farmAccessService.requireRole(farmA, operatorA, Role.OWNER, Role.ADMIN))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
          assertThat(ex.getCode()).isEqualTo("FORBIDDEN");
        });

    assertThatThrownBy(() -> farmAccessService.requireRole(farmA, ownerB, Role.OWNER))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
          assertThat(ex.getCode()).isEqualTo("NOT_FOUND");
        });

    assertThatThrownBy(() -> farmAccessService.requireRole(farmA, inactiveUser, Role.OPERATOR))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
          assertThat(ex.getCode()).isEqualTo("NOT_FOUND");
        });
  }

  private void insertUserWithPgcryptPassword(UUID userId, String username) {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, crypt('KipEggDev123!', gen_salt('bf', 10)))",
        userId,
        username);
  }
}
