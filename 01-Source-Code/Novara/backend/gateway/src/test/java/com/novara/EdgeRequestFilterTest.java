package com.novara;

import static org.junit.jupiter.api.Assertions.*;

import com.novara.gateway.EdgeRequestFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class EdgeRequestFilterTest {

  @Test
  void untrustedIdentityAndInternalHeadersAreRemoved() {
    var e = MockServerWebExchange.from(
      MockServerHttpRequest.get("/api/orders")
        .header("X-User-Id", "1")
        .header("X-Role", "ADMIN")
        .header("X-Internal-Token", "spoof")
        .header("Authorization", "Bearer real")
        .header("X-Correlation-ID", "safe-id")
    );
    new EdgeRequestFilter()
      .filter(e, next -> {
        var h = next.getRequest().getHeaders();
        assertNull(h.getFirst("X-User-Id"));
        assertNull(h.getFirst("X-Role"));
        assertNull(h.getFirst("X-Internal-Token"));
        assertEquals("Bearer real", h.getFirst("Authorization"));
        assertEquals("safe-id", h.getFirst("X-Correlation-ID"));
        return Mono.empty();
      })
      .block();
  }

  @Test
  void malformedCorrelationIdIsReplaced() {
    var e = MockServerWebExchange.from(
      MockServerHttpRequest.get("/api/products").header("X-Correlation-ID", "unsafe id")
    );
    new EdgeRequestFilter()
      .filter(e, n -> {
        assertTrue(n.getRequest().getHeaders().getFirst("X-Correlation-ID").matches("[a-z0-9-]{36}"));
        return Mono.empty();
      })
      .block();
  }
}
