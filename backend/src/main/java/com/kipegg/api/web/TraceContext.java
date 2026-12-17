package com.kipegg.api.web;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/** Manages request trace identifiers propagated via MDC and HTTP headers. */
public final class TraceContext {

  public static final String HEADER_NAME = "X-Trace-Id";
  public static final String TRACEPARENT_HEADER = "traceparent";
  public static final String MDC_KEY = "traceId";
  private static final Pattern SAFE_TRACE_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
  private static final int MAX_LOG_TOKEN_LENGTH = 200;

  private TraceContext() {}

  /** Returns the current traceId from MDC or generates a new 32-character hex identifier. */
  public static String currentTraceId() {
    String current = MDC.get(MDC_KEY);
    return (current != null && !current.isBlank()) ? current : generateTraceId();
  }

  /** Resolves a safe traceId from X-Trace-Id, W3C traceparent, or generates a new one. */
  public static String resolve(String traceIdHeader, String traceparentHeader) {
    if (traceIdHeader != null) {
      String trimmed = traceIdHeader.trim();
      if (SAFE_TRACE_ID.matcher(trimmed).matches()) {
        return trimmed;
      }
    }
    if (traceparentHeader != null) {
      String[] parts = traceparentHeader.trim().split("-");
      if (parts.length == 4 && SAFE_TRACE_ID.matcher(parts[1]).matches()) {
        return parts[1];
      }
    }
    return generateTraceId();
  }

  /** Strips control characters and caps length to prevent log injection. */
  public static String sanitizeForLog(String value) {
    if (value == null || value.isBlank()) {
      return "-";
    }
    StringBuilder sb = new StringBuilder(Math.min(value.length(), MAX_LOG_TOKEN_LENGTH));
    for (int i = 0; i < value.length() && sb.length() < MAX_LOG_TOKEN_LENGTH; i++) {
      char ch = value.charAt(i);
      sb.append((ch >= 0x20 && ch != 0x7F) ? ch : '_');
    }
    return sb.toString();
  }

  private static String generateTraceId() {
    return UUID.randomUUID().toString().replace("-", "");
  }
}
