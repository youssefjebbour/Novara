package com.novara.common;

import java.util.UUID;

public final class CorrelationIds {

  public static final String HEADER = "X-Correlation-ID";

  private CorrelationIds() {}

  public static String normalize(String value) {
    return value != null && value.matches("[a-zA-Z0-9-]{1,80}") ? value : UUID.randomUUID().toString();
  }
}
