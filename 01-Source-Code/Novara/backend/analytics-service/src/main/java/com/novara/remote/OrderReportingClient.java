package com.novara.remote;

import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-order")
public interface OrderReportingClient {
  @GetMapping("/internal/orders/business") Map<String,Object> business(@RequestParam("days") int days);
  @GetMapping("/internal/orders/report")
  Map<String, Object> report(@RequestParam("days") int days);

  @GetMapping("/internal/orders/rankings")
  List<Map<String, Object>> rankings(@RequestParam("days") int days, @RequestParam("limit") int limit);

  @GetMapping("/internal/orders/context")
  Map<String, Object> context();
}
