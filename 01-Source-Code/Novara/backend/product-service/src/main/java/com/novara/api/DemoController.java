package com.novara.api;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RefreshScope
public class DemoController {

  @Value("${demo.message:Welcome to NOVARA}")
  private String message;

  @GetMapping("/api/demo/config")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public Map<String, Object> config() {
    return Map.of("message", message, "instance", System.getenv().getOrDefault("HOSTNAME", "local"));
  }
}
