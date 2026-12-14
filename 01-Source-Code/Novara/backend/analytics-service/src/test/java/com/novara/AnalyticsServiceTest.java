package com.novara;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.novara.api.ApiException;
import com.novara.remote.*;
import com.novara.service.AnalyticsService;
import java.util.*;
import org.junit.jupiter.api.Test;

class AnalyticsServiceTest {

  OrderReportingClient orders = mock(OrderReportingClient.class);
  UserClient users = mock(UserClient.class);
  ProductClient products = mock(ProductClient.class);
  AnalyticsService service = new AnalyticsService(orders, users, products);

  @Test
  void fillsMissingDaysAndPreservesPaidRevenueAndRankingOrder() {
    when(orders.report(3)).thenReturn(
      Map.of(
        "from",
        "2026-12-03",
        "to",
        "2026-12-05",
        "revenue",
        12.5,
        "daily",
        List.of(Map.of("day", "2026-12-04", "orders", 2, "revenue", 12.5))
      )
    );
    when(orders.rankings(3, 5)).thenReturn(List.of(Map.of("id", 7, "units", 3, "revenue", 21)));
    when(products.batch(List.of(7L))).thenReturn(
      List.of(Map.of("id", 7, "name", "Item", "sku", "SKU", "images", List.of("/media/item.jpg")))
    );
    when(users.customerCount()).thenReturn(6L);
    var report = service.overview(3);
    var series = (List<Map<String, Object>>) report.get("series");
    assertEquals(3, series.size());
    assertEquals(0, series.getFirst().get("orders"));
    assertEquals(2, series.get(1).get("orders"));
    assertEquals(12.5, report.get("revenue"));
    assertEquals(21, ((List<Map<String, Object>>) report.get("bestSellers")).getFirst().get("revenue"));
    assertFalse(report.containsKey("daily"));
  }

  @Test
  void storefrontRetainsSalesOrderAndExcludesInactiveOrMissingProducts() {
    when(orders.rankings(0, 100)).thenReturn(
      List.of(Map.of("id", 3), Map.of("id", 1), Map.of("id", 9), Map.of("id", 2))
    );
    when(products.batch(List.of(3L, 1L, 9L, 2L))).thenReturn(
      List.of(
        Map.of("id", 2, "active", true),
        Map.of("id", 1, "active", false),
        Map.of("id", 3, "active", true)
      )
    );
    assertEquals(
      List.of(3, 2),
      service
        .bestSellers()
        .stream()
        .map(p -> p.get("id"))
        .toList()
    );
  }

  @Test
  void rejectsInvalidPeriodsBeforeRemoteCalls() {
    assertThrows(ApiException.class, () -> service.overview(0));
    assertThrows(ApiException.class, () -> service.overview(366));
    verifyNoInteractions(orders, users, products);
  }

  @Test
  void missingSourceFailsInsteadOfInventingZeroTotals() {
    when(orders.report(30)).thenThrow(new IllegalStateException("source unavailable"));
    assertThrows(IllegalStateException.class, () -> service.overview(30));
    verifyNoInteractions(users, products);
  }
}
