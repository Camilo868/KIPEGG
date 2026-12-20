package com.kipegg.expenses;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.common.CursorPage;
import com.kipegg.api.error.GlobalExceptionHandler;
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

/** WebMvc contract tests for US-09 expense authentication, validation, and response payloads. */
@WebMvcTest(controllers = ExpenseController.class)
@Import({
  SecurityConfig.class,
  TraceIdFilter.class,
  GlobalExceptionHandler.class,
  JwtTokenService.class
})
@EnableConfigurationProperties(JwtProperties.class)
class ExpenseControllerWebMvcTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtTokenService jwtTokenService;
  @MockitoBean private ExpenseService expenseService;

  @Test
  void requiresAuthenticationOnAllExpenseEndpoints() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID expenseId = UUID.randomUUID();
    String input = validInput();

    mockMvc.perform(get(path(farmId)).param("from", "2026-12-01").param("to", "2026-12-18"))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(post(path(farmId)).header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON).content(input))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(patch(path(farmId) + "/" + expenseId)
            .contentType(MediaType.APPLICATION_JSON).content(input))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(post(path(farmId) + "/" + expenseId + "/void")
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Error\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void rejectsMissingRangeAndIdempotencyHeadersWith400() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID expenseId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_us09");

    mockMvc.perform(get(path(farmId)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("from", "2026-12-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    mockMvc.perform(post(path(farmId)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON).content(validInput()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    mockMvc.perform(post(path(farmId) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Error\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void rejectsInvalidExpenseAndVoidPayloadsWith422() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID expenseId = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_us09");
    String invalid = """
        {"expenseDate":"2026-12-17","category":"FEED","amount":"0.00","description":"  "}
        """;

    mockMvc.perform(post(path(farmId)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON).content(invalid))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fields[*].field", Matchers.hasItems("amount", "description")));
    mockMvc.perform(post(path(farmId) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"   \"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fields[0].field").value("reason"));
  }

  @Test
  void returnsOpenApiExpensePayloadForListCreateUpdateAndVoid() throws Exception {
    UUID farmId = UUID.randomUUID();
    UUID expenseId = UUID.randomUUID();
    UUID lotId = UUID.randomUUID();
    UUID key = UUID.randomUUID();
    String token = jwtTokenService.issueToken(UUID.randomUUID(), "owner_us09");
    ExpenseResponse confirmed = new ExpenseResponse(
        expenseId, farmId, LocalDate.of(2026, 12, 17), ExpenseCategory.FEED, lotId,
        "12500.00", "Alimento", "COP", ExpenseStatus.CONFIRMED, null);
    ExpenseResponse voided = new ExpenseResponse(
        expenseId, farmId, confirmed.expenseDate(), confirmed.category(), lotId,
        confirmed.amount(), confirmed.description(), "COP", ExpenseStatus.VOIDED,
        Instant.parse("2026-12-18T12:00:00Z"));
    when(expenseService.createExpense(eq(farmId), any(), eq(key), any())).thenReturn(confirmed);
    when(expenseService.updateExpense(eq(farmId), eq(expenseId), any(), any())).thenReturn(confirmed);
    when(expenseService.listExpenses(eq(farmId), any(), any(), any(), eq(null), eq(null), eq(null)))
        .thenReturn(new CursorPage<>(List.of(confirmed), null));
    when(expenseService.voidExpense(eq(farmId), eq(expenseId), any(), eq(key), any())).thenReturn(voided);
    String input = """
        {"expenseDate":"2026-12-17","category":"FEED","lotId":"%s","amount":"12500.00","description":"Alimento"}
        """.formatted(lotId);

    mockMvc.perform(post(path(farmId)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(input))
        .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(expenseId.toString()))
        .andExpect(jsonPath("$.currency").value("COP"))
        .andExpect(jsonPath("$.amount").value("12500.00"))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.voidedAt").value(Matchers.nullValue()));
    mockMvc.perform(get(path(farmId)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .param("from", "2026-12-01").param("to", "2026-12-18"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].lotId").value(lotId.toString()))
        .andExpect(jsonPath("$.nextCursor").value(Matchers.nullValue()));
    mockMvc.perform(patch(path(farmId) + "/" + expenseId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON).content(input))
        .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
    mockMvc.perform(post(path(farmId) + "/" + expenseId + "/void")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Error\"}"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOIDED"))
        .andExpect(jsonPath("$.voidedAt").value("2026-12-18T12:00:00Z"));
  }

  private static String path(UUID farmId) {
    return "/api/v1/farms/" + farmId + "/expenses";
  }

  private static String validInput() {
    return "{\"expenseDate\":\"2026-12-17\",\"category\":\"FEED\","
        + "\"amount\":\"12500.00\",\"description\":\"Alimento\"}";
  }
}
