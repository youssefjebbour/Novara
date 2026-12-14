package com.novara.common;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class ContractTest {

  @Test
  void pageEnvelopeOwnsImmutableContent() {
    var list = new ArrayList<>(List.of("one"));
    var page = new PageEnvelope<>(list, 0, 10, 1, 1);
    list.add("two");
    assertEquals(1, page.content().size());
    assertThrows(UnsupportedOperationException.class, () -> page.content().add("three"));
  }

  @Test
  void correlationIdsCannotInjectLogLines() {
    assertEquals("safe-123", CorrelationIds.normalize("safe-123"));
    assertTrue(CorrelationIds.normalize("bad\nentry").matches("[a-f0-9-]{36}"));
    assertNotNull(CorrelationIds.normalize(null));
  }
}
