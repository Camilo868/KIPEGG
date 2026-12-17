package com.kipegg.dashboard;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DashboardMetrics(
    LocalDate from,
    LocalDate to,
    UUID lotId,
    String currency,
    long eggsTotal,
    long goodEggs,
    String feedKg,
    long deaths,
    Long birdDays,
    Long liveBirds,
    Long availableEggs,
    String layingRatePct,
    String mortalityRatePct,
    String feedKgPerGoodEgg,
    String feedCostPerGoodEgg,
    String revenue,
    String expenses,
    String margin,
    List<String> warnings) {}
