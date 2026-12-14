package com.novara;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.novara.api.SentinelDemoController;
import com.novara.remote.ProductClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SentinelDemoControllerTest {

  @Test
  void providerExceptionsOpenTheActualCircuitAndStopCallingProvider() {
    ProductClient product = mock(ProductClient.class);
    when(product.batch(any())).thenThrow(new IllegalStateException("Unavailable test provider"));
    SentinelDemoController controller = new SentinelDemoController(product);
    controller.rules();
    try {
      Map<String, Object> result = null;
      for (int attempt = 0; attempt < 8; attempt++) {
        result = controller.catalog();
        assertEquals(true, result.get("degraded"));
        if ("CIRCUIT_OPEN".equals(result.get("protection"))) break;
      }
      assertNotNull(result);
      assertEquals("CIRCUIT_OPEN", result.get("protection"));
      clearInvocations(product);
      assertEquals("CIRCUIT_OPEN", controller.catalog().get("protection"));
      verifyNoInteractions(product);
    } finally {
      DegradeRuleManager.loadRules(List.of());
      FlowRuleManager.loadRules(List.of());
    }
  }
}
