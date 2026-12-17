package com.kipegg.sales;

import com.kipegg.api.common.EggGrade;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** Input line item belonging to {@link SaleInput}. */
public record SaleLineInput(
    @NotNull(message = "La clasificación de huevos es obligatoria.")
    EggGrade grade,

    @NotNull(message = "Las unidades vendidas son obligatorias.")
    @Min(value = 1, message = "Las unidades vendidas deben ser al menos 1.")
    @Max(value = Integer.MAX_VALUE, message = "Las unidades exceden el máximo permitido.")
    Integer units,

    @Min(value = 0, message = "Los cartones no pueden ser negativos.")
    @Max(value = Integer.MAX_VALUE, message = "Los cartones exceden el máximo permitido.")
    Integer cartons,

    @NotNull(message = "El precio por huevo es obligatorio.")
    @Pattern(
        regexp = "^(?!0\\.00$)(?:0|[1-9][0-9]{0,11})\\.[0-9]{2}$",
        message = "El precio unitario debe ser un decimal positivo con dos decimales.")
    String unitPrice,

    @NotEmpty(message = "Cada línea debe incluir al menos una asignación por lote.")
    @Size(max = 100, message = "Una línea no puede superar 100 asignaciones.")
    List<@Valid SaleAllocationDto> allocations) {

  public int normalizedCartons() {
    return cartons == null ? 0 : cartons;
  }

  public BigDecimal unitPriceDecimal() {
    return new BigDecimal(unitPrice);
  }
}
