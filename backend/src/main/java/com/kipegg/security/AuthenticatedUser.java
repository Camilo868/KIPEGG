package com.kipegg.security;

import com.kipegg.api.error.ApiException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Authenticated user identity extracted from a validated Bearer JWT. */
public record AuthenticatedUser(UUID userId, String username) {

  /** Resolves the authenticated user from Spring Security's {@link Authentication}. */
  public static AuthenticatedUser fromAuthentication(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken jwtAuth)
        || !authentication.isAuthenticated()) {
      throw ApiException.unauthenticated("Se requiere autenticación Bearer válida.");
    }
    return fromJwt(jwtAuth.getToken());
  }

  /** Resolves the authenticated user from a validated {@link Jwt}. */
  public static AuthenticatedUser fromJwt(Jwt jwt) {
    String subject = jwt.getSubject();
    String username = jwt.getClaimAsString("username");
    if (subject == null || subject.isBlank() || username == null || username.isBlank()) {
      throw ApiException.unauthenticated("El token de acceso no contiene la identidad requerida.");
    }
    try {
      return new AuthenticatedUser(UUID.fromString(subject), username);
    } catch (IllegalArgumentException ex) {
      throw ApiException.unauthenticated("El token de acceso contiene un identificador inválido.");
    }
  }
}
