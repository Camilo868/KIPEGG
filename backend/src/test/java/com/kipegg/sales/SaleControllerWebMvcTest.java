package com.kipegg.sales;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.EggGrade;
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
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** WebMvc contract tests for {@link SaleController} authentication, validation, and payloads. */
@WebMvcTest(controllers = SaleController.class)
@Import({
  SecurityConfig.class,
  TraceIdFilter.class,
  GlobalExceptionHandler.class,
  JwtTokenService.class
})
@EnableConfigurationProperties(JwtProperties.class)
class SaleControllerWebMvcTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JwtTokenService jwtTokenService;

  @MockitoBean
  private SaleService saleService;

  @Test
  void requiresAuthenticationOnSalesEndpoints() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID saleId = UUID.randomUUID();

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/sales")
            .param("from", "2026-12-01")
            .param("to", "2026-12-17"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/sales/" + saleId))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales/" + saleId + "/void")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Error\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void rejectsMissingRequiredParamsOrIdempotencyHeadersWith400() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID saleId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "admin_a");

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header(TraceContext.HEADER_NAME, "trace-sales-400")
            .param("from", "2026-12-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").value("trace-sales-400"));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Error\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void rejectsInvalidSaleAndVoidPayloadsWith422ValidationError() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID saleId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_a");

    String invalidSaleBody = """
        {
          "saleDate": "2026-12-14",
          "customerName": "   ",
          "items": [
            {
              "grade": "A",
              "units": 30,
              "cartons": 1,
              "unitPrice": "0.00",
              "allocations": []
            }
          ]
        }
        """;

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(invalidSaleBody))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields[*].field", Matchers.hasItems(
            "customerName", "items[0].unitPrice", "items[0].allocations")));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"   \"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields[0].field").value("reason"));
  }

  @Test
  void returns201And200WithOpenApiSaleContractPayload() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID saleId = UUID.randomUUID();
    UUID lineId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    UUID idemKey = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_a");

    SaleResponse created = new SaleResponse(
        saleId,
        farmId,
        LocalDate.of(2026, 12, 14),
        "Consumidor final",
        null,
        null,
        List.of(new SaleLineResponse(
            lineId,
            EggGrade.A,
            30,
            1,
            30,
            "800.00",
            List.of(new SaleAllocationDto(lotId, 30)))),
        "COP",
        "24000.00",
        SaleStatus.CONFIRMED,
        null,
        AllocationStatus.COMPLETE);

    when(saleService.createSale(eq(farmId), any(), eq(idemKey), any())).thenReturn(created);
    when(saleService.listSales(eq(farmId), any(), eq(LocalDate.of(2026, 12, 1)),
        eq(LocalDate.of(2026, 12, 17)), eq(null), eq(null)))
        .thenReturn(new CursorPage<>(List.of(created), null));

    SaleResponse voided = new SaleResponse(
        saleId,
        farmId,
        LocalDate.of(2026, 12, 14),
        "Consumidor final",
        null,
        null,
        created.items(),
        "COP",
        "24000.00",
        SaleStatus.VOIDED,
        Instant.parse("2026-12-14T15:30:00Z"),
        AllocationStatus.COMPLETE);
    when(saleService.voidSale(eq(farmId), eq(saleId), any(), eq(idemKey), any())).thenReturn(voided);

    String validSaleBody = """
        {
          "saleDate": "2026-12-14",
          "customerName": "Consumidor final",
          "items": [
            {
              "grade": "A",
              "units": 30,
              "cartons": 1,
              "unitPrice": "800.00",
              "allocations": [{"lotId": "%s", "quantity": 30}]
            }
          ]
        }
        """.formatted(lotId);

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", idemKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(validSaleBody))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(saleId.toString()))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.total").value("24000.00"))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.allocationStatus").value("COMPLETE"))
        .andExpect(jsonPath("$.customerPhone").value(Matchers.nullValue()))
        .andExpect(jsonPath("$.voidedAt").value(Matchers.nullValue()))
        .andExpect(jsonPath("$.items[0].unitsPerCarton").value(30));

    mockMvc.perform(get("/api/v1/farms/" + farmId + "/sales")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("from", "2026-12-01")
            .param("to", "2026-12-17"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(saleId.toString()))
        .andExpect(jsonPath("$.nextCursor").value(Matchers.nullValue()));

    mockMvc.perform(post("/api/v1/farms/" + farmId + "/sales/" + saleId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", idemKey.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"Error de digitación\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("VOIDED"))
        .andExpect(jsonPath("$.voidedAt").value("2026-12-14T15:30:00Z"));
  }
}
