package com.kipegg.farm;

import com.kipegg.api.common.Role;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Farm resource returned by US-02 endpoints (matches OpenAPI Farm schema). */
public record FarmResponse(
    UUID id,
    String name,
    String timezone,
    int unitsPerCarton,
    String currency,
    Role role,
    OffsetDateTime createdAt) {}
