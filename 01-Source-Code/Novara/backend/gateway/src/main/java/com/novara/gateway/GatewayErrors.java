package com.novara.gateway;

import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;

@Component
@Order(-2)
public class GatewayErrors implements ErrorWebExceptionHandler {

  public Mono<Void> handle(ServerWebExchange e, Throwable t) {
    if (e.getResponse().isCommitted()) return Mono.error(t);
    int status = t instanceof ResponseStatusException r ? r.getStatusCode().value() : 503;
    e.getResponse().setStatusCode(HttpStatusCode.valueOf(status));
    e.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
    try {
      byte[] b = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(
        java.util.Map.of(
          "status",
          status,
          "message",
          status == 404 ? "Resource not found" : "A required service is unavailable. Retry shortly."
        )
      );
      return e.getResponse().writeWith(Mono.just(e.getResponse().bufferFactory().wrap(b)));
    } catch (Exception ex) {
      return Mono.error(ex);
    }
  }
}
