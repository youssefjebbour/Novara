package com.novara.common;

import java.time.Instant;
import java.util.Map;

public record ApiError(
  String message,
  int status,
  String path,
  Instant timestamp,
  Map<String, String> fields
) {}
