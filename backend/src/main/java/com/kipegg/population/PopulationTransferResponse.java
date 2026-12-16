package com.kipegg.population;

import java.util.UUID;

/** API representation of an atomic transfer between two lots matching OpenAPI {@code Transfer}. */
public record PopulationTransferResponse(
    UUID transferId,
    PopulationEventResponse source,
    PopulationEventResponse destination) {}
