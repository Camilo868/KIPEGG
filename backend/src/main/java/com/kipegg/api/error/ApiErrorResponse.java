package com.kipegg.api.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Uniform REST API error payload conforming to OpenAPI Error schema. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
    String code,
    String message,
    String traceId,
    List<ApiFieldError> fields) {

  public ApiErrorResponse(String code, String message, String traceId) {
    this(code, message, traceId, null);
  }
}
