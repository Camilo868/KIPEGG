package com.kipegg.security;

import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Enforces farm-level isolation and RBAC against {@code farm_user}.
 * Non-members and inactive members receive 404 NOT_FOUND to avoid leaking farm existence.
 */
@Service
public class FarmAccessService {

  private final JdbcTemplate jdbcTemplate;

  public FarmAccessService(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /** Verifies active membership and required role for the authenticated JWT principal. */
  public FarmMembership requireRole(
      UUID farmId,
      Authentication authentication,
      Role... allowedRoles) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return requireRole(farmId, user.userId(), allowedRoles);
  }

  /** Verifies active membership and required role for a given userId and farmId. */
  public FarmMembership requireRole(UUID farmId, UUID userId, Role... allowedRoles) {
    List<Role> roles = jdbcTemplate.query(
        "SELECT role FROM farm_user WHERE farm_id = ? AND user_id = ? AND active = true",
        (rs, rowNum) -> Role.valueOf(rs.getString("role")),
        farmId,
        userId);

    if (roles.isEmpty()) {
      throw ApiException.notFound("La granja solicitada no existe o no está disponible.");
    }

    Role assignedRole = roles.getFirst();
    if (allowedRoles.length > 0 && Arrays.stream(allowedRoles).noneMatch(r -> r == assignedRole)) {
      throw ApiException.forbidden("El rol en la granja no permite esta acción.");
    }

    return new FarmMembership(farmId, userId, assignedRole);
  }
}
