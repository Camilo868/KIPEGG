package com.kipegg.api.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Populates MDC and X-Trace-Id response header for every incoming request. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    String traceId = TraceContext.resolve(
        request.getHeader(TraceContext.HEADER_NAME),
        request.getHeader(TraceContext.TRACEPARENT_HEADER));

    MDC.put(TraceContext.MDC_KEY, traceId);
    request.setAttribute(TraceContext.MDC_KEY, traceId);
    response.setHeader(TraceContext.HEADER_NAME, traceId);

    try {
      filterChain.doFilter(request, response);
    } finally {
      MDC.remove(TraceContext.MDC_KEY);
    }
  }
}
