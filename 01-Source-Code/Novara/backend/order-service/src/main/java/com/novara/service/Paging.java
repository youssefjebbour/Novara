package com.novara.service;

import com.novara.api.ApiException;
import java.util.*;
import org.springframework.data.domain.*;

public final class Paging {

  public static Pageable page(int page, int size, String sort, Set<String> allowed) {
    String[] bits = sort.split(",");
    String field = bits[0];
    if (!allowed.contains(field)) throw ApiException.bad("Unsupported sort field");
    if (page < 0 || size < 1 || size > 100) throw ApiException.bad(
      "Page must be nonnegative and size must be 1–100"
    );
    return PageRequest.of(
      page,
      size,
      Sort.by(
        bits.length > 1 && bits[1].equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC,
        field
      ).and(Sort.by("id"))
    );
  }

  public static String like(String q) {
    return (
      "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
    );
  }
}
