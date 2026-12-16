package com.kipegg.inventory;

import java.time.LocalDate;
import java.util.List;

/** API response for egg inventory matching OpenAPI {@code Inventory}. */
public record InventoryResponse(
    LocalDate asOf,
    LocalDate from,
    List<InventoryLineResponse> items) {}
