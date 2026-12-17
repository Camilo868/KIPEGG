package com.kipegg.sales;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** Request payload for {@code POST /api/v1/farms/{farmId}/sales}. */
public record SaleInput(
    @NotNull(message = "La fecha de la venta es obligatoria.")
    LocalDate saleDate,

    @NotBlank(message = "El nombre del cliente es obligatorio.")
    @Size(max = 160, message = "El nombre del cliente no puede superar 160 caracteres.")
    String customerName,

    @Size(min = 1, max = 50, message = "El teléfono del cliente debe tener entre 1 y 50 caracteres.")
    String customerPhone,

    @Size(min = 1, max = 160, message = "El lugar de compra debe tener entre 1 y 160 caracteres.")
    String purchaseLocation,

    @NotEmpty(message = "La venta debe incluir al menos una línea de detalle.")
    @Size(max = 100, message = "La venta no puede superar 100 líneas.")
    List<@Valid SaleLineInput> items) {}
