package com.novara.api;

import com.alibaba.csp.sentinel.*;
import com.alibaba.csp.sentinel.slots.block.*;
import com.alibaba.csp.sentinel.slots.block.degrade.*;
import com.alibaba.csp.sentinel.slots.block.flow.*;
import com.novara.remote.ProductClient;
import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
public class SentinelDemoController {

  private final ProductClient products;

  public SentinelDemoController(ProductClient p) {
    products = p;
  }

  @PostConstruct
  public void rules() {
    FlowRule flow = new FlowRule("provider-catalog");
    flow.setGrade(RuleConstant.FLOW_GRADE_QPS);
    flow.setCount(10);
    FlowRuleManager.loadRules(List.of(flow));
    DegradeRule rule = new DegradeRule("provider-catalog");
    rule.setGrade(RuleConstant.DEGRADE_GRADE_EXCEPTION_COUNT);
    rule.setCount(2);
    rule.setMinRequestAmount(3);
    rule.setStatIntervalMs(60000);
    rule.setTimeWindow(10);
    DegradeRuleManager.loadRules(List.of(rule));
    com.alibaba.csp.sentinel.slots.block.degrade.circuitbreaker.EventObserverRegistry.getInstance().addStateChangeObserver(
      "novara-catalog",
      (previous, current, changedRule, snapshot) ->
        org.slf4j.LoggerFactory.getLogger(getClass()).info(
          "SENTINEL_CIRCUIT {} {} -> {} exceptions={}",
          changedRule.getResource(),
          previous,
          current,
          snapshot
        )
    );
  }

  @GetMapping("/api/demo/catalog")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public Map<String, Object> catalog() {
    Entry entry = null;
    try {
      entry = SphU.entry("provider-catalog");
      var data = products.batch(List.of(1L, 2L));
      return Map.of("degraded", false, "reason", "LIVE_PROVIDER", "products", data);
    } catch (BlockException ex) {
      return Map.of(
        "degraded",
        true,
        "reason",
        "SENTINEL_BLOCKED",
        "products",
        List.of(),
        "protection",
        ex instanceof DegradeException ? "CIRCUIT_OPEN" : "RATE_LIMIT"
      );
    } catch (Exception ex) {
      Tracer.traceEntry(ex, entry);
      return Map.of("degraded", true, "reason", "PROVIDER_UNAVAILABLE", "products", List.of());
    } finally {
      if (entry != null) entry.exit();
    }
  }
}
