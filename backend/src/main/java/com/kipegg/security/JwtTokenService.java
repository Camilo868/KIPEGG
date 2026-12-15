package com.kipegg.security;

import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Issues and validates HS256 Bearer JWT tokens for KipEgg sessions. */
@Service
public class JwtTokenService {

  private final JwtProperties properties;
  private final JwtEncoder jwtEncoder;
  private final JwtDecoder jwtDecoder;

  public JwtTokenService(
      JwtProperties properties,
      JwtEncoder jwtEncoder,
      JwtDecoder jwtDecoder) {
    this.properties = properties;
    this.jwtEncoder = jwtEncoder;
    this.jwtDecoder = jwtDecoder;
  }

  /** Issues a signed Bearer JWT containing userId as subject and username claim. */
  public String issueToken(UUID userId, String username) {
    Instant now = Instant.now();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    JwtClaimsSet claims = JwtClaimsSet.builder()
        .issuer(properties.issuer())
        .issuedAt(now)
        .expiresAt(now.plusSeconds(properties.expirationSeconds()))
        .subject(userId.toString())
        .claim("username", username)
        .build();
    return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }

  /** Decodes and validates a signed JWT token. */
  public Jwt decode(String token) {
    return jwtDecoder.decode(token);
  }

  public long expiresInSeconds() {
    return properties.expirationSeconds();
  }
}
