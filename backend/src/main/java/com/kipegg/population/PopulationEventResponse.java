package com.kipegg.population;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** API representation of a {@code population_event} row matching OpenAPI {@code PopulationEvent}. */
public record PopulationEventResponse(
    UUID id,
    UUID lotId,
    LocalDate eventDate,
    PopulationEventType eventType,
    int quantity,
    String reason,
    UUID createdBy,
    UUID dailyRecordId,
    UUID transferId,
    Instant createdAt) {}
