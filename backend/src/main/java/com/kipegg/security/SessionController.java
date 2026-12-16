package com.kipegg.security;

import com.kipegg.api.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Session entry point shared by the admin and mobile workspaces. */
@RestController
public class SessionController {
  private final JdbcTemplate jdbc;
  private final PasswordEncoder passwords;
  private final JwtTokenService tokens;
  private final String dummyPasswordHash;

  public SessionController(JdbcTemplate jdbc, PasswordEncoder passwords, JwtTokenService tokens) {
    this.jdbc = jdbc;
    this.passwords = passwords;
    this.tokens = tokens;
    this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
  }

  @PostMapping("/api/v1/auth/login")
  public ResponseEntity<Session> login(@Valid @RequestBody LoginInput form) {
    if (form.password().getBytes(StandardCharsets.UTF_8).length > 72) {
      throw invalidCredentials();
    }
    Account account = jdbc.query("""
        SELECT id, username, password_hash FROM app_user WHERE username = ?
        """, (rs, row) -> new Account(rs.getObject("id", UUID.class), rs.getString("username"),
        rs.getString("password_hash")), form.username()).stream().findFirst().orElse(null);
    boolean verified = passwords.matches(form.password(),
        account == null ? dummyPasswordHash : account.passwordHash());
    if (!verified || account == null) {
      throw invalidCredentials();
    }
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Session(
        tokens.issueToken(account.id(), account.username()), "Bearer", tokens.expiresInSeconds(),
        account.id(), account.username()));
  }

  private ApiException invalidCredentials() {
    return ApiException.unauthenticated("Credenciales inválidas, vencidas o ausentes.");
  }

  record LoginInput(@NotBlank @Size(max = 80) String username,
                    @NotBlank @Size(max = 128) String password) {}

  public record Session(String accessToken, String tokenType, long expiresIn, UUID userId,
                        String username) {}

  private record Account(UUID id, String username, String passwordHash) {}
}
