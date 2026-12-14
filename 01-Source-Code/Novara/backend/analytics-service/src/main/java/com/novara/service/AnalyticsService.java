package com.novara.service;

import com.novara.api.ApiException;
import com.novara.remote.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;

/** Stateless report composition. Source services exclusively own their databases. */
@Service
public class AnalyticsService {

  private final OrderReportingClient orders;
  private final UserClient users;
  private final ProductClient products;

  public AnalyticsService(OrderReportingClient orders, UserClient users, ProductClient products) {
    this.orders = orders;
    this.users = users;
    this.products = products;
  }

  public Map<String, Object> overview(int days) {
    if (days < 1 || days > 365) throw ApiException.bad("Days must be between 1 and 365");
    var result = new LinkedHashMap<>(orders.report(days));
    result.put("days", days);
    result.put("totalCustomers", users.customerCount());
    result.put("lowStock", products.lowStock());
    var raw = (List<Map<String, Object>>) result.remove("daily");
    var byDate = new HashMap<String, Map<String, Object>>();
    raw.forEach(row -> byDate.put(row.get("day").toString(), row));
    var start = LocalDate.parse(result.get("from").toString());
    var series = new ArrayList<Map<String, Object>>();
    for (int i = 0; i < days; i++) {
      var day = start.plusDays(i).toString();
      var row = byDate.get(day);
      series.add(
        Map.of(
          "day",
          day,
          "orders",
          row == null ? 0 : row.get("orders"),
          "revenue",
          row == null ? BigDecimal.ZERO : row.get("revenue")
        )
      );
    }
    result.put("series", series);
    var ranked = orders.rankings(days, 5).stream().map(LinkedHashMap<String, Object>::new).toList();
    var metadata = metadata(ranked);
    for (var row : ranked) {
      var product = metadata.get(((Number) row.get("id")).longValue());
      if (product != null) {
        row.put("name", product.get("name"));
        row.put("sku", product.get("sku"));
        var images = (List<?>) product.get("images");
        row.put("image", images.isEmpty() ? "" : images.getFirst());
      }
    }
    result.put("bestSellers", ranked);
    return result;
  }
  public Map<String,Object> business(int days){var result=new LinkedHashMap<>(orders.business(days));result.put("lowStock",products.lowStock());return result;}

  private Map<Long, Map<String, Object>> metadata(List<? extends Map<String, Object>> ranks) {
    var result = new HashMap<Long, Map<String, Object>>();
    if (!ranks.isEmpty()) products
      .batch(
        ranks
          .stream()
          .map(p -> ((Number) p.get("id")).longValue())
          .toList()
      )
      .forEach(p -> result.put(((Number) p.get("id")).longValue(), p));
    return result;
  }

  public List<Map<String, Object>> bestSellers() {
    var ranks = orders.rankings(0, 100);
    var metadata = metadata(ranks);
    return ranks
      .stream()
      .map(r -> metadata.get(((Number) r.get("id")).longValue()))
      .filter(Objects::nonNull)
      .filter(p -> Boolean.TRUE.equals(p.get("active")))
      .limit(4)
      .toList();
  }
}
