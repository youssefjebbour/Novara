package com.novara.api;

import com.novara.api.Views.*;
import com.novara.security.AuthService.Identity;
import com.novara.service.*;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class StoreController {

  private final CatalogService catalog;

  public StoreController(CatalogService c) {
    catalog = c;
  }

  @GetMapping({ "/products", "/products/search" })
  public com.novara.common.PageEnvelope<ProductView> products(
    @RequestParam(required = false) String q,
    @RequestParam(required = false) Long category,
    @RequestParam(required = false) BigDecimal minPrice,
    @RequestParam(required = false) BigDecimal maxPrice,
    @RequestParam(required = false) Boolean featured,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "12") int size,
    @RequestParam(defaultValue = "createdAt,desc") String sort
  ) {
    return catalog.list(q, category, minPrice, maxPrice, featured, null, page, size, sort, false);
  }

  @GetMapping("/products/{id}")
  public ProductView product(@PathVariable Long id) {
    return catalog.get(id, false);
  }

  @GetMapping("/categories")
  public List<CategoryView> categories() {
    return catalog.categories();
  }

  @GetMapping("/categories/{id}/products")
  public com.novara.common.PageEnvelope<ProductView> categoryProducts(
    @PathVariable Long id,
    @RequestParam(defaultValue = "0") int page
  ) {
    return catalog.list(null, id, null, null, null, null, page, 12, "name,asc", false);
  }
}
