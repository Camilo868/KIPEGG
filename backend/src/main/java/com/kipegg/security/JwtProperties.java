package com.kipegg.security;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWT signing and validation settings bound from {@code kipegg.security.jwt}. */
@ConfigurationProperties(prefix = "kipegg.security.jwt")
public record JwtProperties(
    String secret,
    long expirationSeconds,
    String issuer) {

  public JwtProperties {
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException(
          "kipegg.security.jwt.secret must be at least 32 UTF-8 bytes");
    }
    if (expirationSeconds < 1 || expirationSeconds > 86_400) {
      throw new IllegalArgumentException(
          "kipegg.security.jwt.expiration-seconds must be between 1 and 86400");
    }
    if (issuer == null || issuer.isBlank()) {
      issuer = "kipegg-api";
    }
  }
}
