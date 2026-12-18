package com.kipegg.expenses;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Response projection matching OpenAPI {@code Expense}. */
public record ExpenseResponse(
    UUID id,
    UUID farmId,
    LocalDate expenseDate,
    ExpenseCategory category,
    UUID lotId,
    String amount,
    String description,
    String currency,
    ExpenseStatus status,
    Instant voidedAt) {}
