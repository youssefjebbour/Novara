package com.novara.remote;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-analytics")
public interface AnalyticsClient {
  @GetMapping("/internal/analytics/overview")
  Map<String, Object> overview(@RequestParam("days") int days);
}
