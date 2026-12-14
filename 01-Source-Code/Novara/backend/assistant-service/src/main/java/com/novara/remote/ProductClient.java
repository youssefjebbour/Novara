package com.novara.remote;

import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-product")
public interface ProductClient {
  @GetMapping("/internal/products/context")
  Map<String,Object> context(@RequestParam("q") String q,@RequestParam("customer") boolean customer,@RequestParam(value="productId",required=false) Long productId);
  @PostMapping("/internal/products/batch")
  List<Map<String, Object>> batch(@RequestBody List<Long> ids);

  @GetMapping("/internal/products/low-stock")
  long lowStock();

  @GetMapping("/internal/products/low-stock/details")
  Map<String, Object> lowStockDetails();
}
