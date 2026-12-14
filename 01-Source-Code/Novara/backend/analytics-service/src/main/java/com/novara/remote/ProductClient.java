package com.novara.remote;

import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-product")
public interface ProductClient {
  @PostMapping("/internal/products/batch")
  List<Map<String, Object>> batch(@RequestBody List<Long> ids);

  @GetMapping("/internal/products/low-stock")
  long lowStock();

  @GetMapping("/internal/products/low-stock/details")
  Map<String, Object> lowStockDetails();
}
