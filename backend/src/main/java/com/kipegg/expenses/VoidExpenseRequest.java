package com.kipegg.expenses;

import jakarta.validation.constraints.NotBlank;

/** Request payload for {@code POST /expenses/{expenseId}/void}. */
public record VoidExpenseRequest(
    @NotBlank(message = "El motivo de anulación es obligatorio.")
    String reason) {}
