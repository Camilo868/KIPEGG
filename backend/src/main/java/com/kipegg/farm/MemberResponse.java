package com.kipegg.farm;

import com.kipegg.api.common.Role;
import java.util.UUID;

/** Farm membership resource returned by US-02 member endpoints. */
public record MemberResponse(UUID userId, String username, Role role, boolean active) {}
