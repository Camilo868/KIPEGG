package com.kipegg.population;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Request payload for recording a manual {@code ADDITION} or {@code MORTALITY} event. */
public record AdjustmentInput(
    @NotNull(message = "La fecha del movimiento es obligatoria.")
    LocalDate eventDate,

    @NotNull(message = "El tipo de movimiento es obligatorio.")
    @Pattern(
        regexp = "ADDITION|MORTALITY",
        message = "El tipo de movimiento debe ser ADDITION o MORTALITY.")
    String eventType,

    @NotNull(message = "La cantidad de aves es obligatoria.")
    @Min(value = 1, message = "La cantidad debe ser un entero positivo.")
    @Max(value = Integer.MAX_VALUE, message = "La cantidad excede el máximo permitido.")
    Integer quantity,

    @NotBlank(message = "El motivo del movimiento es obligatorio.")
    @Size(max = 255, message = "El motivo no puede superar 255 caracteres.")
    String reason) {}
