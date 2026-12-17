package com.kipegg.sales;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response projection matching OpenAPI {@code Sale}. */
public record SaleResponse(
    UUID id,
    UUID farmId,
    LocalDate saleDate,
    String customerName,
    String customerPhone,
    String purchaseLocation,
    List<SaleLineResponse> items,
    String currency,
    String total,
    SaleStatus status,
    Instant voidedAt,
    AllocationStatus allocationStatus) {

  public SaleResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
