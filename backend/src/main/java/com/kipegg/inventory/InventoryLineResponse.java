package com.kipegg.inventory;

import com.kipegg.api.common.EggGrade;
import java.util.UUID;

/** Single inventory balance line per lot and egg grade matching OpenAPI {@code InventoryLine}. */
public record InventoryLineResponse(
    UUID lotId,
    EggGrade grade,
    int produced,
    int sold,
    int available) {}
