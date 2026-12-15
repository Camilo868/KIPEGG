package com.kipegg.api.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** Domain or HTTP contract exception rendered via {@link GlobalExceptionHandler}. */
public class ApiException extends RuntimeException {

  private final HttpStatus status;
  private final String code;
  private final List<ApiFieldError> fields;

  public ApiException(HttpStatus status, String code, String message) {
    this(status, code, message, null);
  }

  public ApiException(
      HttpStatus status,
      String code,
      String message,
      List<ApiFieldError> fields) {
    super(message);
    this.status = status;
    this.code = code;
    this.fields = (fields == null || fields.isEmpty()) ? null : List.copyOf(fields);
  }

  public HttpStatus getStatus() {
    return status;
  }

  public String getCode() {
    return code;
  }

  public List<ApiFieldError> getFields() {
    return fields;
  }

  public static ApiException badRequest(String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
  }

  public static ApiException invalidDateRange(String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", message);
  }

  public static ApiException unauthenticated(String message) {
    return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", message);
  }

  public static ApiException forbidden(String message) {
    return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
  }

  public static ApiException notFound(String message) {
    return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
  }

  public static ApiException conflict(String code, String message) {
    return new ApiException(HttpStatus.CONFLICT, code, message);
  }

  public static ApiException validationError(String message, List<ApiFieldError> fields) {
    return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR", message, fields);
  }

  public static ApiException rateLimited(String message) {
    return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", message);
  }

  public static ApiException serviceUnavailable(String message) {
    return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", message);
  }
}
