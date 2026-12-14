package com.novara.api;

import com.novara.service.AnalyticsService;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class AnalyticsController {

  private final AnalyticsService analytics;

  public AnalyticsController(AnalyticsService analytics) {
    this.analytics = analytics;
  }

  @GetMapping({
    "/api/admin/analytics/overview",
    "/api/admin/analytics/revenue",
    "/api/admin/analytics/orders",
    "/internal/analytics/overview",
  })
  public Map<String, Object> overview(@RequestParam(defaultValue = "30") int days) {
    return analytics.overview(days);
  }

  @GetMapping("/api/products/best-sellers")
  public List<Map<String, Object>> bestSellers() {
    return analytics.bestSellers();
  }
  @GetMapping("/api/admin/analytics/business") public Object business(@RequestParam(defaultValue="30") int days){return analytics.business(days);}
}
