package com.novara.api;

import com.novara.api.Views.*;
import com.novara.domain.Model.*;
import com.novara.security.AuthService.Identity;
import com.novara.service.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

  private final CatalogService catalog;

  public AdminController(CatalogService c) {
    catalog = c;
  }

  @GetMapping("/products")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public com.novara.common.PageEnvelope<ProductView> products(
    @RequestParam(required = false) String q,
    @RequestParam(required = false) Long category,
    @RequestParam(required = false) Boolean active,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "12") int size,
    @RequestParam(defaultValue = "createdAt,desc") String sort
  ) {
    return catalog.list(q, category, null, null, null, active, page, size, sort, true);
  }

  @GetMapping("/products/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public ProductView product(@PathVariable Long id) {
    return catalog.get(id, true);
  }

  @PostMapping("/products")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @ResponseStatus(HttpStatus.CREATED)
  public ProductView createProduct(@Valid @RequestBody Requests.ProductInput r) {
    return catalog.save(null, r);
  }

  @PutMapping("/products/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public ProductView updateProduct(@PathVariable Long id, @Valid @RequestBody Requests.ProductInput r) {
    return catalog.save(id, r);
  }

  @DeleteMapping("/products/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deactivate(@PathVariable Long id) {
    catalog.deactivate(id);
  }

  @PostMapping("/categories")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @ResponseStatus(HttpStatus.CREATED)
  public CategoryView category(@Valid @RequestBody Requests.CategoryInput r) {
    return catalog.createCategory(r);
  }

  @PutMapping("/categories/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public CategoryView updateCategory(@PathVariable Long id, @Valid @RequestBody Requests.CategoryInput r) {
    return catalog.updateCategory(id, r);
  }

  @DeleteMapping("/categories/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteCategory(@PathVariable Long id) {
    catalog.deleteCategory(id);
  }

  @GetMapping("/inventory")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public List<ProductView> inventory(
    @RequestParam(required = false) String q,
    @RequestParam(defaultValue = "false") boolean lowStock
  ) {
    return catalog.inventory(q, lowStock);
  }

  @GetMapping("/inventory/movements")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public com.novara.common.PageEnvelope<MovementView> movements(
    @RequestParam(required = false) Long productId,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "20") int size
  ) {
    return catalog.movements(productId, page, size);
  }

  @PostMapping("/inventory/adjustments")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public ProductView adjust(
    @Valid @RequestBody Requests.Adjustment r,
    @AuthenticationPrincipal Identity actor
  ) {
    return catalog.adjust(r, actor.userId());
  }
}
