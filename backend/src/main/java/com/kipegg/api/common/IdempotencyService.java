package com.kipegg.api.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.kipegg.api.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides transactional API idempotency backed by {@code api_idempotency}.
 * Replays identical retries and rejects key reuse with different payloads (409).
 */
@Service
public class IdempotencyService {

  private static final int MAX_OPERATION_LENGTH = 80;

  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper canonicalMapper;

  public IdempotencyService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.canonicalMapper = objectMapper.copy()
        .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
  }

  /** Result wrapper distinguishing a fresh execution from a replayed response. */
  public record IdempotentResponse<T>(HttpStatus status, T body, boolean replayed) {

    public ResponseEntity<T> toResponseEntity() {
      return ResponseEntity.status(status).body(body);
    }
  }

  private record StoredRecord(String requestHash, int responseStatus, String responseBody) {}

  /**
   * Executes {@code action} or replays the stored response within the same transaction.
   */
  @Transactional
  public <T> IdempotentResponse<T> execute(
      UUID farmId,
      UUID userId,
      String operation,
      UUID idempotencyKey,
      Object requestPayload,
      HttpStatus successStatus,
      Class<T> responseType,
      Supplier<T> action) {
    validateInputs(farmId, userId, operation, idempotencyKey, successStatus);

    String requestHash = hashRequest(operation, requestPayload);
    String lockKey = farmId + ":" + userId + ":" + operation + ":" + idempotencyKey;
    jdbcTemplate.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
        Object.class,
        lockKey);

    List<StoredRecord> existing = jdbcTemplate.query(
        "SELECT request_hash, response_status, response_body::text "
            + "FROM api_idempotency "
            + "WHERE farm_id = ? AND user_id = ? AND operation = ? AND request_key = ? "
            + "FOR UPDATE",
        (rs, rowNum) -> new StoredRecord(
            rs.getString("request_hash"),
            rs.getInt("response_status"),
            rs.getString("response_body")),
        farmId,
        userId,
        operation,
        idempotencyKey);

    if (!existing.isEmpty()) {
      StoredRecord stored = existing.getFirst();
      if (!MessageDigest.isEqual(
          stored.requestHash().getBytes(StandardCharsets.UTF_8),
          requestHash.getBytes(StandardCharsets.UTF_8))) {
        throw ApiException.conflict(
            "IDEMPOTENCY_KEY_REUSED",
            "La clave de idempotencia ya fue utilizada con un contenido distinto.");
      }
      T replayedBody = deserialize(stored.responseBody(), responseType);
      return new IdempotentResponse<>(HttpStatus.valueOf(stored.responseStatus()), replayedBody, true);
    }

    T body = action.get();
    String serializedBody = serialize(body);
    jdbcTemplate.update(
        "INSERT INTO api_idempotency "
            + "(farm_id, user_id, operation, request_key, request_hash, response_status, response_body) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)",
        farmId,
        userId,
        operation,
        idempotencyKey,
        requestHash,
        successStatus.value(),
        serializedBody);

    return new IdempotentResponse<>(successStatus, body, false);
  }

  private void validateInputs(
      UUID farmId,
      UUID userId,
      String operation,
      UUID idempotencyKey,
      HttpStatus successStatus) {
    if (farmId == null || userId == null || idempotencyKey == null) {
      throw ApiException.badRequest("Faltan identificadores requeridos para idempotencia.");
    }
    if (operation == null || operation.isBlank() || operation.length() > MAX_OPERATION_LENGTH) {
      throw new IllegalArgumentException("operation must be 1..80 characters");
    }
    if (successStatus == null || !successStatus.is2xxSuccessful()) {
      throw new IllegalArgumentException("successStatus must be a 2xx HTTP status");
    }
  }

  private String hashRequest(String operation, Object requestPayload) {
    String canonicalPayload = serialize(requestPayload == null ? "" : requestPayload);
    String normalized = operation + "\n" + canonicalPayload;
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
    }
  }

  private String serialize(Object value) {
    try {
      return canonicalMapper.writeValueAsString(value);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Failed to serialize idempotency payload", ex);
    }
  }

  private <T> T deserialize(String json, Class<T> responseType) {
    try {
      return canonicalMapper.readValue(json, responseType);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Failed to deserialize stored idempotency response", ex);
    }
  }
}
