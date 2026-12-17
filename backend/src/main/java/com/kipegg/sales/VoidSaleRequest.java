package com.kipegg.sales;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request payload for {@code POST /api/v1/farms/{farmId}/sales/{saleId}/void}. */
public record VoidSaleRequest(
    @NotBlank(message = "El motivo de anulación es obligatorio.")
    @Size(max = 255, message = "El motivo de anulación no puede superar 255 caracteres.")
    String reason) {}
