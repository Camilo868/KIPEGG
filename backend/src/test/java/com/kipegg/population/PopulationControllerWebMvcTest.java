package com.kipegg.population;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.common.CursorPage;
import com.kipegg.api.error.GlobalExceptionHandler;
import com.kipegg.api.web.TraceContext;
import com.kipegg.api.web.TraceIdFilter;
import com.kipegg.security.JwtProperties;
import com.kipegg.security.JwtTokenService;
import com.kipegg.security.SecurityConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** WebMvc contract tests for {@link PopulationController} validation, auth, and HTTP mapping. */
@WebMvcTest(controllers = PopulationController.class)
@Import({
  SecurityConfig.class,
  TraceIdFilter.class,
  GlobalExceptionHandler.class,
  JwtTokenService.class
})
@EnableConfigurationProperties(JwtProperties.class)
class PopulationControllerWebMvcTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JwtTokenService jwtTokenService;

  @MockitoBean
  private PopulationService populationService;

  @Test
  void requiresAuthenticationOnPopulationRoutes() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/lots/" + lotId + "/population-events"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void rejectsMissingIdempotencyKeyWith400BadRequest() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "operator_a");

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/lots/" + lotId + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "eventDate": "2026-12-15",
                  "eventType": "MORTALITY",
                  "quantity": 2,
                  "reason": "Golpe de calor"
                }
                """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void rejectsInvalidAdjustmentFieldsWith422ValidationError() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "operator_a");

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/lots/" + lotId + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header(TraceContext.HEADER_NAME, "trace-pop-422")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "eventDate": "2026-12-15",
                  "eventType": "TRANSFER_IN",
                  "quantity": 0,
                  "reason": "   "
                }
                """))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.traceId").value("trace-pop-422"))
        .andExpect(jsonPath("$.fields[*].field", hasItem("eventType")))
        .andExpect(jsonPath("$.fields[*].field", hasItem("quantity")))
        .andExpect(jsonPath("$.fields[*].field", hasItem("reason")));
  }

  @Test
  void returns201And200WithContractPayloadWhenValid() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    UUID key = UUID.randomUUID();
    String token = jwtTokenService.issueToken(userId, "operator_a");

    PopulationEventResponse response = new PopulationEventResponse(
        eventId,
        lotId,
        LocalDate.of(2026, 12, 15),
        PopulationEventType.MORTALITY,
        3,
        "Mortalidad natural",
        userId,
        null,
        null,
        Instant.parse("2026-12-15T18:00:00Z"));

    when(populationService.recordAdjustment(eq(farmId), eq(lotId), any(), eq(key), any()))
        .thenReturn(response);
    when(populationService.listEvents(eq(farmId), eq(lotId), any(), any(), any()))
        .thenReturn(new CursorPage<>(List.of(response), null));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/lots/" + lotId + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "eventDate": "2026-12-15",
                  "eventType": "MORTALITY",
                  "quantity": 3,
                  "reason": "Mortalidad natural"
                }
                """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(eventId.toString()))
        .andExpect(jsonPath("$.eventType").value("MORTALITY"))
        .andExpect(jsonPath("$.quantity").value(3))
        .andExpect(jsonPath("$.createdBy").value(userId.toString()));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/lots/" + lotId + "/population-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(eventId.toString()))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());
  }
}
