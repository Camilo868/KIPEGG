package com.kipegg.api.error;

import com.kipegg.api.web.TraceContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Translates exceptions into the uniform KipEgg {@link ApiErrorResponse}. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private static final int MAX_MESSAGE_LENGTH = 500;

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ApiErrorResponse> handleApiException(ApiException ex) {
    return build(ex.getStatus(), ex.getCode(), ex.getMessage(), ex.getFields());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
    Stream<ApiFieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
        .map(err -> new ApiFieldError(err.getField(), normalizeText(err.getDefaultMessage(), "Valor inválido")));
    Stream<ApiFieldError> globalErrors = ex.getBindingResult().getGlobalErrors().stream()
        .map(err -> new ApiFieldError(err.getObjectName(), normalizeText(err.getDefaultMessage(), "Datos inválidos")));

    List<ApiFieldError> fields = Stream.concat(fieldErrors, globalErrors)
        .sorted(Comparator.comparing(ApiFieldError::field).thenComparing(ApiFieldError::message))
        .toList();

    return build(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "VALIDATION_ERROR",
        "La solicitud contiene errores de validación.",
        fields);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
    List<ApiFieldError> fields = ex.getConstraintViolations().stream()
        .map(this::toFieldError)
        .sorted(Comparator.comparing(ApiFieldError::field).thenComparing(ApiFieldError::message))
        .toList();
    return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Parámetros de solicitud inválidos.", fields);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
    return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "El cuerpo JSON es inválido o tiene un formato incorrecto.", null);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    String message = "El parámetro '" + ex.getName() + "' tiene un formato inválido.";
    return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, null);
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ApiErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
    String message = "Falta el parámetro requerido '" + ex.getParameterName() + "'.";
    return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, null);
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  public ResponseEntity<ApiErrorResponse> handleMissingHeader(MissingRequestHeaderException ex) {
    String message = "Falta la cabecera requerida '" + ex.getHeaderName() + "'.";
    return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, null);
  }

  @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
  public ResponseEntity<ApiErrorResponse> handleNotFound(Exception ex) {
    return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "El recurso solicitado no existe.", null);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
    return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Método HTTP no permitido para esta ruta.", null);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
    String traceId = TraceContext.currentTraceId();
    log.error("Unhandled API exception traceId={}", traceId, ex);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(new ApiErrorResponse(
            "INTERNAL_ERROR",
            "Ocurrió un error interno al procesar la solicitud.",
            traceId,
            null));
  }

  private ApiFieldError toFieldError(ConstraintViolation<?> violation) {
    String path = violation.getPropertyPath().toString();
    int lastDot = path.lastIndexOf('.');
    String field = lastDot >= 0 ? path.substring(lastDot + 1) : path;
    if (field.isBlank()) {
      field = "parameter";
    }
    return new ApiFieldError(field, normalizeText(violation.getMessage(), "Valor inválido"));
  }

  private ResponseEntity<ApiErrorResponse> build(
      HttpStatus status,
      String code,
      String message,
      List<ApiFieldError> fields) {
    List<ApiFieldError> normalizedFields = (fields == null || fields.isEmpty()) ? null : fields;
    return ResponseEntity.status(status)
        .body(new ApiErrorResponse(
            code,
            normalizeText(message, status.getReasonPhrase()),
            TraceContext.currentTraceId(),
            normalizedFields));
  }

  private String normalizeText(String text, String fallback) {
    String effective = (text == null || text.isBlank()) ? fallback : text.trim();
    return effective.length() > MAX_MESSAGE_LENGTH
        ? effective.substring(0, MAX_MESSAGE_LENGTH)
        : effective;
  }
}
