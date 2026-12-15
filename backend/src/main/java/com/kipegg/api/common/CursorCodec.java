package com.kipegg.api.common;

import com.kipegg.api.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Validates pagination limits and encodes/decodes opaque URL-safe cursors. */
public final class CursorCodec {

  public static final int DEFAULT_LIMIT = 25;
  public static final int MIN_LIMIT = 1;
  public static final int MAX_LIMIT = 100;
  public static final int MAX_CURSOR_LENGTH = 1000;

  private CursorCodec() {}

  /** Normalizes optional limit within [1, 100], defaulting to 25. */
  public static int normalizeLimit(Integer limit) {
    if (limit == null) {
      return DEFAULT_LIMIT;
    }
    if (limit < MIN_LIMIT || limit > MAX_LIMIT) {
      throw ApiException.badRequest(
          "El parámetro 'limit' debe estar entre " + MIN_LIMIT + " y " + MAX_LIMIT + ".");
    }
    return limit;
  }

  /** Encodes a cursor payload into an opaque URL-safe Base64 token. */
  public static String encode(String payload) {
    if (payload == null || payload.isEmpty()) {
      return null;
    }
    String encoded = Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
    if (encoded.length() > MAX_CURSOR_LENGTH) {
      throw new IllegalArgumentException("Encoded cursor exceeds max length " + MAX_CURSOR_LENGTH);
    }
    return encoded;
  }

  /** Decodes an opaque cursor token, returning null when absent and failing on invalid values. */
  public static String decode(String cursor) {
    if (cursor == null) {
      return null;
    }
    if (cursor.isBlank() || cursor.length() > MAX_CURSOR_LENGTH) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      byte[] decoded = Base64.getUrlDecoder().decode(cursor);
      String value = new String(decoded, StandardCharsets.UTF_8);
      if (value.isEmpty()) {
        throw ApiException.badRequest("El cursor de paginación es inválido.");
      }
      return value;
    } catch (IllegalArgumentException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }
}
