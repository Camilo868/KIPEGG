package com.kipegg.inventory;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.common.EggGrade;
import com.kipegg.api.error.GlobalExceptionHandler;
import com.kipegg.api.web.TraceContext;
import com.kipegg.api.web.TraceIdFilter;
import com.kipegg.security.JwtProperties;
import com.kipegg.security.JwtTokenService;
import com.kipegg.security.SecurityConfig;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** WebMvc contract tests for {@link InventoryController} authentication, params, and payload. */
@WebMvcTest(controllers = InventoryController.class)
@Import({
  SecurityConfig.class,
  TraceIdFilter.class,
  GlobalExceptionHandler.class,
  JwtTokenService.class
})
@EnableConfigurationProperties(JwtProperties.class)
class InventoryControllerWebMvcTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JwtTokenService jwtTokenService;

  @MockitoBean
  private InventoryService inventoryService;

  @Test
  void requiresAuthenticationOnInventoryEndpoint() throws Exception {
    UUID farmId = UUID.randomUUID();
    mockMvc.perform(get("/api/v1/farms/" + farmId + "/inventory").param("asOf", "2026-12-16"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void rejectsMissingAsOfOrInvalidGradeWith400BadRequest() throws Exception {
    UUID farmId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "admin_a");

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header(TraceContext.HEADER_NAME, "trace-inv-400"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").value("trace-inv-400"));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("asOf", "2026-12-16")
            .param("grade", "INVALID"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void returns200WithInventoryContractPayload() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "admin_a");
    LocalDate asOf = LocalDate.of(2026, 12, 16);

    InventoryResponse response = new InventoryResponse(
        asOf,
        null,
        List.of(new InventoryLineResponse(lotId, EggGrade.A, 120, 30, 90)));

    when(inventoryService.getInventory(eq(farmId), any(), eq(asOf), eq(null), eq(lotId), eq(EggGrade.A)))
        .thenReturn(response);

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/inventory")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("asOf", "2026-12-16")
            .param("lotId", lotId.toString())
            .param("grade", "A"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asOf").value("2026-12-16"))
        .andExpect(jsonPath("$.from").doesNotExist())
        .andExpect(jsonPath("$.items[0].lotId").value(lotId.toString()))
        .andExpect(jsonPath("$.items[0].grade").value("A"))
        .andExpect(jsonPath("$.items[0].produced").value(120))
        .andExpect(jsonPath("$.items[0].sold").value(30))
        .andExpect(jsonPath("$.items[0].available").value(90));
  }
}
