package com.novara.gateway;

import java.util.*;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class EdgeRequestFilter implements GlobalFilter, Ordered {

  public int getOrder() {
    return -100;
  }

  public Mono<Void> filter(ServerWebExchange e, GatewayFilterChain c) {
    String candidate = e.getRequest().getHeaders().getFirst("X-Correlation-ID");
    String id = com.novara.common.CorrelationIds.normalize(candidate);
    var request = e
      .getRequest()
      .mutate()
      .headers(h -> {
        new ArrayList<>(h.keySet()).forEach(k -> {
          String n = k.toLowerCase(Locale.ROOT);
          if (
            n.startsWith("x-user") ||
            n.startsWith("x-role") ||
            n.startsWith("x-identity") ||
            n.startsWith("x-auth") ||
            n.startsWith("x-internal") ||
            n.equals("x-service-token")
          ) h.remove(k);
        });
        h.set("X-Correlation-ID", id);
      })
      .build();
    e.getResponse().getHeaders().set("X-Correlation-ID", id);
    return c.filter(e.mutate().request(request).build());
  }
}
