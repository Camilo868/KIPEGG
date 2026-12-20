package com.kipegg.expenses;

import com.kipegg.api.common.CursorPage;
import com.kipegg.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for listing, registering, correcting, and voiding expenses ({@code US-09}). */
@RestController
@RequestMapping("/api/v1/farms/{farmId}/expenses")
public class ExpenseController {

  private final ExpenseService expenseService;

  public ExpenseController(ExpenseService expenseService) {
    this.expenseService = expenseService;
  }

  @GetMapping
  public CursorPage<ExpenseResponse> listExpenses(
      @PathVariable UUID farmId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) UUID lotId,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return expenseService.listExpenses(farmId, user, from, to, lotId, cursor, limit);
  }

  @PostMapping
  public ResponseEntity<ExpenseResponse> createExpense(
      @PathVariable UUID farmId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody ExpenseInput input,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    ExpenseResponse created = expenseService.createExpense(farmId, user, idempotencyKey, input);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @PatchMapping("/{expenseId}")
  public ExpenseResponse updateExpense(
      @PathVariable UUID farmId,
      @PathVariable UUID expenseId,
      @Valid @RequestBody ExpenseInput input,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return expenseService.updateExpense(farmId, expenseId, user, input);
  }

  @PostMapping("/{expenseId}/void")
  public ExpenseResponse voidExpense(
      @PathVariable UUID farmId,
      @PathVariable UUID expenseId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody VoidExpenseRequest request,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return expenseService.voidExpense(farmId, expenseId, user, idempotencyKey, request);
  }
}
