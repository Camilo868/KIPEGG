package com.kipegg.expenses;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.UUID;

/** Complete editable expense payload matching OpenAPI {@code ExpenseInput}. */
public record ExpenseInput(
    @NotNull(message = "La fecha del gasto es obligatoria.") LocalDate expenseDate,
    @NotNull(message = "La categoría del gasto es obligatoria.") ExpenseCategory category,
    UUID lotId,
    @NotBlank(message = "El importe es obligatorio.")
    @Pattern(
        regexp = "^(?!0\\.00$)(?:0|[1-9][0-9]{0,11})\\.[0-9]{2}$",
        message = "El importe debe ser positivo y tener exactamente dos decimales.")
    String amount,
    @NotBlank(message = "La descripción es obligatoria.")
    String description) {}
