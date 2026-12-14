package com.novara.assistant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.remote.AnalyticsClient;
import com.novara.remote.OrderReportingClient;
import com.novara.remote.ProductClient;
import java.util.*;
import org.junit.jupiter.api.Test;

class BusinessContextTest {

  @Test
  void unavailableRemoteSourcesStayUnknownWhileLocalOrdersRemainAvailable() throws Exception {
    var analytics = mock(AnalyticsClient.class);
    var products = mock(ProductClient.class);
    var orders = mock(OrderReportingClient.class);
    when(analytics.overview(30)).thenThrow(new IllegalStateException("private service details"));
    when(products.lowStockDetails()).thenThrow(new IllegalStateException("private service details"));
    when(orders.context()).thenReturn(Map.of("allTimeOrderCount", 17L));
    var json = new ObjectMapper().findAndRegisterModules();
    var snapshot = json.readTree(new BusinessContext(analytics, products, orders, json).snapshot(30));
    assertEquals(17, snapshot.path("allTimeOrderCount").asInt());
    assertTrue(snapshot.path("analytics").asText().startsWith("Unavailable:"));
    assertTrue(snapshot.path("lowStockProducts").asText().startsWith("Unavailable:"));
    assertFalse(snapshot.toString().contains("private service details"));
  }
}
