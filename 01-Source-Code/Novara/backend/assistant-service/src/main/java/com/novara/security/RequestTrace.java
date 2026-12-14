package com.novara.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@Component
public class RequestTrace extends OncePerRequestFilter {

  protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c)
    throws IOException, ServletException
  {
    String id = com.novara.common.CorrelationIds.normalize(
      r.getHeader(com.novara.common.CorrelationIds.HEADER)
    );
    MDC.put("correlationId", id);
    s.setHeader("X-Correlation-ID", id);
    s.setHeader(
      "X-Service-Instance",
      System.getenv().getOrDefault("HOSTNAME", "local") +
        ":" +
        System.getenv().getOrDefault("API_PORT", "8087")
    );
    try {
      c.doFilter(r, s);
    } finally {
      MDC.remove("correlationId");
    }
  }
}
