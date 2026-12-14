package com.novara.assistant;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.remote.AnalyticsClient;
import com.novara.remote.OrderReportingClient;
import com.novara.remote.ProductClient;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class BusinessContext {

  private final AnalyticsClient analytics;
  private final ProductClient products;
  private final OrderReportingClient orders;
  private final ObjectMapper json;

  public BusinessContext(
    AnalyticsClient analytics,
    ProductClient products,
    OrderReportingClient orders,
    ObjectMapper json
  ) {
    this.analytics = analytics;
    this.products = products;
    this.orders = orders;
    this.json = json;
  }

  public String snapshot(int days) {
    Map<String, Object> context = new LinkedHashMap<>();
    context.put("capturedAtUtc", Instant.now());
    context.put("currency", "USD");
    context.put(
      "scope",
      "NOVARA workspace; selected analytics period " +
        days +
        " days, UTC. Payments and shipping are simulated in this application."
    );
    context.put(
      "definitions",
      "Period revenue is payments currently PAID for orders created within the period, not profit. Best sellers count non-cancelled, non-failed-payment orders with no operation pending (including unpaid COD), ranked by units; their revenue is line-item value, not collected revenue. Pending orders and low stock are current/all-time. Low stock includes active products at or below their configured threshold. No advertising, traffic, conversion, costs, margins or prior-period comparison data is available."
    );
    try {
      var overview = new LinkedHashMap<>(analytics.overview(days));
      var series = (List<?>) overview.remove("series");
      overview.put("lastSevenDaysOfPeriod", series.subList(Math.max(0, series.size() - 7), series.size()));
      var best = (List<Map<String, Object>>) overview.get("bestSellers");
      overview.put(
        "bestSellers",
        best
          .stream()
          .map(p -> select(p, "id", "name", "sku", "units", "revenue"))
          .toList()
      );
      context.put("analytics", overview);
    } catch (RuntimeException e) {
      context.put(
        "analytics",
        "Unavailable: an analytics source could not be reached. Do not infer period totals or best sellers."
      );
    }
    try {
      context.put("lowStockProducts", products.lowStockDetails());
    } catch (RuntimeException e) {
      context.put("lowStockProducts", "Unavailable: product service could not be reached.");
    }
    // Order remains authoritative; a failed essential order snapshot prevents a misleading answer.
    context.putAll(orders.context());
    context.put(
      "recentActivityLimit",
      "Only the 8 most recently created orders are shown, not the full audit log. Low stock shows at most 20 products; its count covers all active low-stock products."
    );
    try {
      return json.writeValueAsString(context);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Could not prepare business context");
    }
  }
  public String productSnapshot(String query){
    try{return json.writeValueAsString(products.context(query,false,null));}
    catch(Exception e){throw new IllegalStateException("Product catalog is unavailable");}
  }

  private Map<String, Object> select(Map<String, Object> source, String... keys) {
    var result = new LinkedHashMap<String, Object>();
    for (String key : keys) if (source.containsKey(key)) result.put(key, source.get(key));
    return result;
  }
}
