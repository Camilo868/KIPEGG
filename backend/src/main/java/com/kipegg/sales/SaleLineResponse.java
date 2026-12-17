package com.kipegg.sales;

import com.kipegg.api.common.EggGrade;
import java.util.List;
import java.util.UUID;

/** Response projection matching OpenAPI {@code SaleLine}. */
public record SaleLineResponse(
    UUID id,
    EggGrade grade,
    int units,
    int cartons,
    Integer unitsPerCarton,
    String unitPrice,
    List<SaleAllocationDto> allocations) {

  public SaleLineResponse {
    allocations = allocations == null ? List.of() : List.copyOf(allocations);
  }
}
