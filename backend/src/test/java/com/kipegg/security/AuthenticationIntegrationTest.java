package com.kipegg.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kipegg.api.web.TraceContext;
import com.kipegg.support.TestPostgresProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-01 integration tests: login, JWT issuance/expiry, password handling, and
 * role/farm authorization against PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthenticationIntegrationTest {

  private static final String PASSWORD = "K1pEgg!Segura";

  @Autowired
  private MockMvc mvc;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private ObjectMapper mapper;

  @Autowired
  private PasswordEncoder passwordEncoder;

  @Autowired
  private JwtTokenService jwtTokenService;

  @Autowired
  private JwtProperties jwtProperties;

  @Autowired
  private JwtEncoder jwtEncoder;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  @Test
  void loginReturnsBearerTokenWithConfiguredExpiryIdentityAndNoStore() throws Exception {
    UUID userId = insertUser("owner_" + shortId(), PASSWORD);
    String username = usernameOf(userId);
    UUID farmId = insertFarm("Granja Login");
    addMembership(farmId, userId, "OWNER", true);

    String body = mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .header(TraceContext.HEADER_NAME, "trace-login-1")
            .content(loginJson(username, PASSWORD)))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-login-1"))
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(jsonPath("$.expiresIn").value(jwtProperties.expirationSeconds()))
        .andExpect(jsonPath("$.userId").value(userId.toString()))
        .andExpect(jsonPath("$.username").value(username))
        .andExpect(jsonPath("$.accessToken").isNotEmpty())
        .andReturn().getResponse().getContentAsString();

    JsonNode response = mapper.readTree(body);
    String token = response.get("accessToken").asText();
    Jwt jwt = jwtTokenService.decode(token);

    assertThat(jwt.getSubject()).isEqualTo(userId.toString());
    assertThat(jwt.getClaimAsString("username")).isEqualTo(username);
    assertThat(jwt.getClaimAsString("iss")).isEqualTo(jwtProperties.issuer());
    assertThat(jwt.getIssuedAt()).isNotNull();
    assertThat(jwt.getExpiresAt()).isNotNull();
    assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).getSeconds())
        .isEqualTo(jwtProperties.expirationSeconds());

    assertThat(body).doesNotContain(PASSWORD);
    String storedHash = jdbc.queryForObject(
        "SELECT password_hash FROM app_user WHERE id = ?", String.class, userId);
    assertThat(storedHash).isNotEqualTo(PASSWORD).startsWith("$2");
    assertThat(body).doesNotContain(storedHash);

    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(farmId.toString()))
        .andExpect(jsonPath("$.items[0].role").value("OWNER"));
  }

  @Test
  void failedLoginIsGenericAndDoesNotLeakCredentials() throws Exception {
    UUID userId = insertUser("operator_" + shortId(), PASSWORD);
    String username = usernameOf(userId);
    String storedHash = jdbc.queryForObject(
        "SELECT password_hash FROM app_user WHERE id = ?", String.class, userId);

    String unknownBody = mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .header(TraceContext.HEADER_NAME, "trace-fail-1")
            .content(loginJson("missing_" + shortId(), PASSWORD)))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-fail-1"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").value("trace-fail-1"))
        .andReturn().getResponse().getContentAsString();

    String wrongPasswordBody = mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .header(TraceContext.HEADER_NAME, "trace-fail-1")
            .content(loginJson(username, "Incorrecta!")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andReturn().getResponse().getContentAsString();

    String tooLongPasswordBody = mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .header(TraceContext.HEADER_NAME, "trace-fail-1")
            .content(loginJson(username, "x".repeat(73))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andReturn().getResponse().getContentAsString();

    assertThat(wrongPasswordBody).isEqualTo(unknownBody);
    assertThat(tooLongPasswordBody).isEqualTo(unknownBody);
    assertThat(unknownBody)
        .doesNotContain(PASSWORD)
        .doesNotContain("Incorrecta!")
        .doesNotContain(storedHash)
        .doesNotContain(username);
    assertThat(mapper.readTree(unknownBody).get("message").asText())
        .isNotBlank()
        .doesNotContain("usuario")
        .doesNotContain("contraseña");
  }

  @Test
  void loginValidationRejectsInvalidInputWithUniformErrors() throws Exception {
    mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .header(TraceContext.HEADER_NAME, "trace-val-1")
            .content("{}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-val-1"))
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.traceId").value("trace-val-1"))
        .andExpect(jsonPath("$.fields", hasSize(2)))
        .andExpect(jsonPath("$.fields[0].field").value("password"))
        .andExpect(jsonPath("$.fields[1].field").value("username"));

    mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(loginJson(" ", " ")))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields", hasSize(2)));

    mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void expiredMalformedAndIncompleteTokensAreRejectedWith401() throws Exception {
    UUID userId = UUID.randomUUID();

    mvc.perform(get("/api/v1/farms").header(TraceContext.HEADER_NAME, "trace-no-token"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-no-token"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").value("trace-no-token"));

    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    Instant past = Instant.now().minus(Duration.ofMinutes(5));
    String expiredToken = signToken(JwtClaimsSet.builder()
        .issuer(jwtProperties.issuer())
        .issuedAt(past.minusSeconds(60))
        .expiresAt(past)
        .subject(userId.toString())
        .claim("username", "expired_user")
        .build());
    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    String incompleteToken = signToken(JwtClaimsSet.builder()
        .issuer(jwtProperties.issuer())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .subject(userId.toString())
        .build());
    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + incompleteToken))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void rolesFarmIsolationAndInactiveMembershipAreEnforcedForLoggedInUsers() throws Exception {
    UUID farmA = insertFarm("Granja A");
    UUID farmB = insertFarm("Granja B");

    UUID ownerA = insertUser("owner_a_" + shortId(), PASSWORD);
    UUID adminA = insertUser("admin_a_" + shortId(), PASSWORD);
    UUID operatorA = insertUser("operator_a_" + shortId(), PASSWORD);
    UUID ownerB = insertUser("owner_b_" + shortId(), PASSWORD);
    UUID inactiveA = insertUser("inactive_a_" + shortId(), PASSWORD);

    String ownerAUsername = usernameOf(ownerA);
    String adminAUsername = usernameOf(adminA);
    String operatorAUsername = usernameOf(operatorA);
    String ownerBUsername = usernameOf(ownerB);
    String inactiveAUsername = usernameOf(inactiveA);

    addMembership(farmA, ownerA, "OWNER", true);
    addMembership(farmA, adminA, "ADMIN", true);
    addMembership(farmA, operatorA, "OPERATOR", true);
    addMembership(farmA, inactiveA, "OPERATOR", false);
    addMembership(farmB, ownerB, "OWNER", true);

    String ownerAToken = login(ownerAUsername, PASSWORD);
    String adminAToken = login(adminAUsername, PASSWORD);
    String operatorAToken = login(operatorAUsername, PASSWORD);
    String ownerBToken = login(ownerBUsername, PASSWORD);
    String inactiveAToken = login(inactiveAUsername, PASSWORD);

    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").value(farmA.toString()))
        .andExpect(jsonPath("$.items[0].role").value("OWNER"));

    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorAToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].role").value("OPERATOR"));

    mvc.perform(get("/api/v1/farms/{farmId}/lots", farmA)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorAToken))
        .andExpect(status().isOk());

    mvc.perform(get("/api/v1/farms/{farmId}/dashboard", farmA)
            .param("from", "2026-01-01")
            .param("to", "2026-01-02")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorAToken))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mvc.perform(get("/api/v1/farms/{farmId}/inventory", farmA)
            .param("asOf", "2026-01-02")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + operatorAToken))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    mvc.perform(get("/api/v1/farms/{farmId}/inventory", farmA)
            .param("asOf", "2026-01-02")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
        .andExpect(status().isOk());

    mvc.perform(get("/api/v1/farms/{farmId}/inventory", farmA)
            .param("asOf", "2026-01-02")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminAToken))
        .andExpect(status().isOk());

    mvc.perform(get("/api/v1/farms/{farmId}/lots", farmB)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mvc.perform(get("/api/v1/farms/{farmId}/lots", farmA)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerBToken))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    mvc.perform(get("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, "Bearer " + inactiveAToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));

    mvc.perform(get("/api/v1/farms/{farmId}/lots", farmA)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + inactiveAToken))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  private UUID insertUser(String username, String password) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, ?)",
        id, username, passwordEncoder.encode(password));
    return id;
  }

  private String usernameOf(UUID userId) {
    return jdbc.queryForObject(
        "SELECT username FROM app_user WHERE id = ?", String.class, userId);
  }

  private UUID insertFarm(String name) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO farm (id, name) VALUES (?, ?)", id, name);
    return id;
  }

  private void addMembership(UUID farmId, UUID userId, String role, boolean active) {
    jdbc.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, ?, ?)",
        farmId, userId, role, active);
  }

  private String loginJson(String username, String password) throws Exception {
    return mapper.writeValueAsString(Map.of("username", username, "password", password));
  }

  private String login(String username, String password) throws Exception {
    String body = mvc.perform(post("/api/v1/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(loginJson(username, password)))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    return mapper.readTree(body).get("accessToken").asText();
  }

  private String signToken(JwtClaimsSet claims) {
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }

  private static String shortId() {
    return UUID.randomUUID().toString().substring(0, 8);
  }
}
