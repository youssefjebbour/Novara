package com.novara.remote;

import feign.RequestInterceptor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;

@Configuration
public class FeignConfig {

  @Bean
  RequestInterceptor internalHeaders(@Value("${app.internal-token}") String token) {
    return t -> {
      t.header("X-Internal-Token", token);
      String id = MDC.get("correlationId");
      if (id != null) t.header("X-Correlation-ID", id);
      org.slf4j.LoggerFactory.getLogger(getClass()).info("FEIGN {} {}", t.method(), t.url());
    };
  }
}
