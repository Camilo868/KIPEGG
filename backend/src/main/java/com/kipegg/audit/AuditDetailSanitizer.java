package com.kipegg.audit;

import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Sanitizes audit detail payloads before persisting into {@code audit_event.detail},
 * stripping sensitive credential keys, redacting embedded tokens, and bounding payload size.
 */
public final class AuditDetailSanitizer {

  public static final String REDACTED = "[REDACTED]";
  static final int MAX_DEPTH = 6;
  static final int MAX_COLLECTION_ITEMS = 50;
  static final int MAX_STRING_LENGTH = 500;

  private static final Set<String> SENSITIVE_WORDS = Set.of(
      "password",
      "passwd",
      "passphrase",
      "secret",
      "token",
      "jwt",
      "authorization",
      "credential",
      "credentials",
      "cookie",
      "cookies",
      "apikey",
      "privatekey",
      "bearer");

  private static final Pattern BEARER_PATTERN =
      Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9\\-._~+/]+=*");
  private static final Pattern JWT_PATTERN =
      Pattern.compile("\\beyJ[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\b");
  private static final Pattern INLINE_SECRET_PATTERN =
      Pattern.compile("(?i)\\b(password|passwd|passphrase|secret|token|authorization|api_?key)\\s*[:=]\\s*\\S+");
  private static final Pattern WORD_SPLIT_PATTERN =
      Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|[_\\-\\s.]+");

  private AuditDetailSanitizer() {}

  /** Returns a sanitized copy safe for storage in {@code audit_event.detail}. */
  public static Map<String, Object> sanitize(Map<String, Object> detail) {
    if (detail == null || detail.isEmpty()) {
      return Map.of();
    }
    return sanitizeMap(detail, 0);
  }

  private static Map<String, Object> sanitizeMap(Map<?, ?> source, int depth) {
    if (depth >= MAX_DEPTH) {
      return Map.of();
    }
    Map<String, Object> sanitized = new LinkedHashMap<>();
    int count = 0;
    for (Map.Entry<?, ?> entry : source.entrySet()) {
      if (count >= MAX_COLLECTION_ITEMS) {
        break;
      }
      if (entry.getKey() == null) {
        continue;
      }
      String key = String.valueOf(entry.getKey()).trim();
      if (key.isEmpty() || isSensitiveKey(key)) {
        continue;
      }
      Object value = sanitizeValue(entry.getValue(), depth + 1);
      if (value != null) {
        sanitized.put(key, value);
        count++;
      }
    }
    return sanitized;
  }

  private static List<Object> sanitizeCollection(Collection<?> source, int depth) {
    if (depth >= MAX_DEPTH) {
      return List.of();
    }
    List<Object> sanitized = new ArrayList<>();
    for (Object item : source) {
      if (sanitized.size() >= MAX_COLLECTION_ITEMS) {
        break;
      }
      Object value = sanitizeValue(item, depth + 1);
      if (value != null) {
        sanitized.add(value);
      }
    }
    return sanitized;
  }

  private static Object sanitizeValue(Object value, int depth) {
    if (value == null || depth > MAX_DEPTH) {
      return null;
    }
    if (value instanceof Map<?, ?> map) {
      Map<String, Object> nested = sanitizeMap(map, depth);
      return nested.isEmpty() ? null : nested;
    }
    if (value instanceof Collection<?> collection) {
      return sanitizeCollection(collection, depth);
    }
    if (value instanceof Object[] array) {
      return sanitizeCollection(List.of(array), depth);
    }
    if (value instanceof Number || value instanceof Boolean || value instanceof UUID) {
      return value;
    }
    if (value instanceof Enum<?> enumValue) {
      return enumValue.name();
    }
    if (value instanceof TemporalAccessor) {
      return value.toString();
    }
    return sanitizeString(String.valueOf(value));
  }

  static boolean isSensitiveKey(String key) {
    String[] parts = WORD_SPLIT_PATTERN.split(key.trim());
    for (String part : parts) {
      String normalizedPart = part.toLowerCase(Locale.ROOT);
      if (SENSITIVE_WORDS.contains(normalizedPart)) {
        return true;
      }
    }
    String compact = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    for (String sensitive : SENSITIVE_WORDS) {
      if (compact.contains(sensitive)) {
        return true;
      }
    }
    return false;
  }

  static String sanitizeString(String raw) {
    if (raw == null) {
      return null;
    }
    String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
    cleaned = BEARER_PATTERN.matcher(cleaned).replaceAll("Bearer " + REDACTED);
    cleaned = JWT_PATTERN.matcher(cleaned).replaceAll(REDACTED);
    cleaned = INLINE_SECRET_PATTERN.matcher(cleaned).replaceAll("$1=" + REDACTED);
    if (cleaned.length() > MAX_STRING_LENGTH) {
      return cleaned.substring(0, MAX_STRING_LENGTH - 3) + "...";
    }
    return cleaned;
  }
}
