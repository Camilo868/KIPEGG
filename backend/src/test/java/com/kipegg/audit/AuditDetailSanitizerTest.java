package com.kipegg.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.kipegg.api.web.TraceContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link AuditDetailSanitizer} and log-safe trace helpers. */
class AuditDetailSanitizerTest {

  @Test
  void stripsSensitiveCredentialKeysRecursivelyWhilePreservingOperationalFields() {
    UUID lotId = UUID.randomUUID();
    Map<String, Object> nestedChanges = new LinkedHashMap<>();
    nestedChanges.put("timezone", Map.of("from", "America/Bogota", "to", "Europe/Madrid"));
    nestedChanges.put("passwordHash", "$2a$10$secret");
    nestedChanges.put("apiKey", "live_key_123");

    Map<String, Object> input = new LinkedHashMap<>();
    input.put("lotId", lotId);
    input.put("unitsPerCarton", 30);
    input.put("active", false);
    input.put("password", "KipEgg123!");
    input.put("accessToken", "tok-123");
    input.put("refresh_token", "ref-456");
    input.put("Authorization", "Bearer raw-header");
    input.put("jwtSecret", "my-jwt-secret");
    input.put("credentials", Map.of("user", "x"));
    input.put("changes", nestedChanges);
    input.put("emptyOptional", null);

    Map<String, Object> sanitized = AuditDetailSanitizer.sanitize(input);

    assertThat(sanitized)
        .containsEntry("lotId", lotId)
        .containsEntry("unitsPerCarton", 30)
        .containsEntry("active", false)
        .containsKey("changes")
        .doesNotContainKeys(
            "password",
            "accessToken",
            "refresh_token",
            "Authorization",
            "jwtSecret",
            "credentials",
            "emptyOptional");

    @SuppressWarnings("unchecked")
    Map<String, Object> changes = (Map<String, Object>) sanitized.get("changes");
    assertThat(changes)
        .containsKey("timezone")
        .doesNotContainKeys("passwordHash", "apiKey");
  }

  @Test
  void masksEmbeddedTokensAndCapsLongStringsAndCollections() {
    String fakeJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyMSJ9.signature123";
    String hugeText = "A".repeat(600);
    List<String> oversizedList = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      oversizedList.add("item-" + i);
    }

    Map<String, Object> sanitized = AuditDetailSanitizer.sanitize(Map.of(
        "reason", "Error auth Bearer my-secret-token and jwt " + fakeJwt + "\npassword=abc",
        "notes", hugeText,
        "entries", oversizedList));

    String reason = String.valueOf(sanitized.get("reason"));
    assertThat(reason)
        .contains("Bearer " + AuditDetailSanitizer.REDACTED)
        .contains(AuditDetailSanitizer.REDACTED)
        .doesNotContain("my-secret-token")
        .doesNotContain(fakeJwt)
        .doesNotContain("password=abc")
        .doesNotContain("\n");

    String notes = String.valueOf(sanitized.get("notes"));
    assertThat(notes).hasSize(AuditDetailSanitizer.MAX_STRING_LENGTH);

    @SuppressWarnings("unchecked")
    List<Object> entries = (List<Object>) sanitized.get("entries");
    assertThat(entries).hasSize(AuditDetailSanitizer.MAX_COLLECTION_ITEMS);
  }

  @Test
  void sanitizesControlCharactersForLogOutput() {
    assertThat(TraceContext.sanitizeForLog("/api/v1/farms\r\nforged=line")).doesNotContain("\r", "\n");
    assertThat(TraceContext.sanitizeForLog(null)).isEqualTo("-");
  }
}
