package com.kipegg.sales;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Lot allocation payload shared by {@link SaleLineInput} and {@link SaleLineResponse}. */
public record SaleAllocationDto(
    @NotNull(message = "El identificador del lote es obligatorio.")
    UUID lotId,

    @NotNull(message = "La cantidad asignada al lote es obligatoria.")
    @Min(value = 1, message = "La cantidad asignada debe ser al menos 1.")
    @Max(value = Integer.MAX_VALUE, message = "La cantidad asignada excede el máximo permitido.")
    Integer quantity) {}
