package com.kipegg.population;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** Request payload for transferring birds between two lots in the same farm. */
public record TransferInput(
    @NotNull(message = "El lote origen es obligatorio.")
    UUID sourceLotId,

    @NotNull(message = "El lote destino es obligatorio.")
    UUID destinationLotId,

    @NotNull(message = "La fecha del traslado es obligatoria.")
    LocalDate eventDate,

    @NotNull(message = "La cantidad de aves es obligatoria.")
    @Min(value = 1, message = "La cantidad debe ser un entero positivo.")
    @Max(value = Integer.MAX_VALUE, message = "La cantidad excede el máximo permitido.")
    Integer quantity,

    @NotBlank(message = "El motivo del traslado es obligatorio.")
    @Size(max = 255, message = "El motivo no puede superar 255 caracteres.")
    String reason) {}
