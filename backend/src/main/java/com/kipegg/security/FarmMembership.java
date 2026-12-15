package com.kipegg.security;

import com.kipegg.api.common.Role;
import java.util.UUID;

/** Active membership and role resolved for a user within a farm. */
public record FarmMembership(UUID farmId, UUID userId, Role role) {}
