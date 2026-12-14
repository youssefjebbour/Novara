package com.novara.remote;

import com.novara.common.InternalContracts.*;
import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-product")
public interface ProductClient {
  @PostMapping("/internal/products/stock-receipts/{id}")
  void receive(@PathVariable("id") String id,@RequestBody StockReceipt receipt);
  @PostMapping("/internal/products/reservations/{id}")
  Reservation reserve(@PathVariable("id") String id, @RequestBody Reserve r);

  @GetMapping("/internal/products/reservations/{id}")
  Reservation reservation(@PathVariable("id") String id);

  @PostMapping("/internal/products/reservations/{id}/finalize")
  Reservation finish(@PathVariable("id") String id);

  @PostMapping("/internal/products/reservations/{id}/release")
  Reservation release(@PathVariable("id") String id);

  @PostMapping("/internal/products/batch")
  List<Map<String, Object>> batch(@RequestBody List<Long> ids);

  @GetMapping("/internal/products/low-stock")
  long lowStock();

  @GetMapping("/internal/products/low-stock/details")
  Map<String, Object> lowStockDetails();
}
