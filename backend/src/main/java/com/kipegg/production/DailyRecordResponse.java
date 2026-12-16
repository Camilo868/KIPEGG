package com.kipegg.production;

import com.kipegg.production.DailyRecordInput.GradeQuantity;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DailyRecordResponse(
    UUID id, UUID lotId, LocalDate recordDate, String feedKg, int eggsTotal, int crackedEggs,
    int goodEggs, int mortality, List<GradeQuantity> grades, String notes,
    UUID createdBy, Instant createdAt) {}
