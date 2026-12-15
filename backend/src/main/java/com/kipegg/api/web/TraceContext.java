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

  private static String generateTraceId() {
    return UUID.randomUUID().toString().replace("-", "");
  }
}
