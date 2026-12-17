package com.kipegg.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** WebMvc contract tests for {@link AuditController} auth, immutability, params, and telemetry. */
@WebMvcTest(controllers = AuditController.class)
@Import({
  SecurityConfig.class,
  TraceIdFilter.class,
  GlobalExceptionHandler.class,
  JwtTokenService.class
})
@EnableConfigurationProperties(JwtProperties.class)
@ExtendWith(OutputCaptureExtension.class)
class AuditControllerWebMvcTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JwtTokenService jwtTokenService;

  @MockitoBean
  private AuditService auditService;

  @Test
  void requiresAuthenticationAndLogsSecurityRejectionWithTraceIdWithoutTokenLeak(
      CapturedOutput output) throws Exception {
    UUID farmId = UUID.randomUUID();
    String badToken = "secret.invalid.jwt.value";

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/audit-events")
            .header(TraceContext.HEADER_NAME, "trace-audit-401")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + badToken)
            .param("from", "2026-12-01")
            .param("to", "2026-12-17"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-audit-401"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.traceId").value("trace-audit-401"));

    assertThat(output.getOut())
        .contains("traceId=trace-audit-401", "status=401", "code=UNAUTHENTICATED")
        .doesNotContain(badToken);
  }

  @Test
  void rejectsMissingOrInvalidDatesWith400AndMutationsWith405() throws Exception {
    UUID farmId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_a");

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/audit-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header(TraceContext.HEADER_NAME, "trace-audit-400")
            .param("from", "2026-12-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").value("trace-audit-400"));

    mockMvc.perform(delete("/api/v1/farms/" + farmId + "/audit-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/audit-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isMethodNotAllowed());

    mockMvc.perform(patch("/api/v1/farms/" + farmId + "/audit-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isMethodNotAllowed());
  }

  @Test
  void returns200WithAuditEventPageContract() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID actorId = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    UUID entityId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(actorId, "owner_a");
    LocalDate from = LocalDate.of(2026, 12, 1);
    LocalDate to = LocalDate.of(2026, 12, 17);

    AuditEventResponse item = new AuditEventResponse(
        eventId,
        actorId,
        "owner_a",
        "SALE_VOIDED",
        "SALE",
        entityId,
        "trace-sale-void",
        Instant.parse("2026-12-17T18:30:00Z"),
        Map.of("reason", "Error de digito", "total", "24000.00"));

    when(auditService.listEvents(eq(farmId), any(), eq(from), eq(to), eq(null), eq(10)))
        .thenReturn(new CursorPage<>(List.of(item), "next-cursor-1"));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/audit-events")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("from", "2026-12-01")
            .param("to", "2026-12-17")
            .param("limit", "10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(eventId.toString()))
        .andExpect(jsonPath("$.items[0].actorUserId").value(actorId.toString()))
        .andExpect(jsonPath("$.items[0].actorUsername").value("owner_a"))
        .andExpect(jsonPath("$.items[0].action").value("SALE_VOIDED"))
        .andExpect(jsonPath("$.items[0].entityType").value("SALE"))
        .andExpect(jsonPath("$.items[0].entityId").value(entityId.toString()))
        .andExpect(jsonPath("$.items[0].traceId").value("trace-sale-void"))
        .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-17T18:30:00Z"))
        .andExpect(jsonPath("$.items[0].detail.reason").value("Error de digito"))
        .andExpect(jsonPath("$.nextCursor").value("next-cursor-1"));
  }
}
