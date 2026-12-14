package com.novara.api;

import com.novara.common.InternalContracts.*;
import com.novara.domain.Repositories.Products;
import com.novara.service.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/products")
public class InternalController {

  private final ReservationService reservations;
  private final CatalogService catalog;
  private final Products products;
  private final Views views;

  public InternalController(ReservationService r, CatalogService c, Products p, Views v) {
    reservations = r;
    catalog = c;
    products = p;
    views = v;
  }

  @PostMapping("/reservations/{id}")
  public Reservation reserve(@PathVariable String id, @Valid @RequestBody Reserve r) {
    return reservations.reserve(id, r);
  }
  @PostMapping("/stock-receipts/{id}")
  public void receive(@PathVariable String id,@Valid @RequestBody StockReceipt receipt){reservations.receive(id,receipt);}

  @GetMapping("/reservations/{id}")
  public Reservation reservation(@PathVariable String id) {
    return reservations.get(id);
  }

  @PostMapping("/reservations/{id}/finalize")
  public Reservation finish(@PathVariable String id) {
    return reservations.finalizeReservation(id);
  }

  @PostMapping("/reservations/{id}/release")
  public Reservation release(@PathVariable String id) {
    return reservations.release(id);
  }

  @PostMapping("/batch")
  @Transactional(readOnly = true)
  public List<Views.ProductView> batch(@RequestBody List<Long> ids) {
    if (ids.size() > 100) throw ApiException.bad("Batch limit 100");
    return products.findAllById(ids).stream().map(views::product).toList();
  }

  @GetMapping("/low-stock")
  public long lowStock() {
    return catalog.inventory(null, true).stream().filter(Views.ProductView::active).count();
  }

  @GetMapping("/low-stock/details")
  public Map<String, Object> lowStockDetails() {
    var low = catalog
      .inventory(null, true)
      .stream()
      .filter(Views.ProductView::active)
      .sorted(Comparator.comparingInt(Views.ProductView::stock).thenComparing(Views.ProductView::id))
      .toList();
    return Map.of(
      "total",
      low.size(),
      "products",
      low
        .stream()
        .limit(20)
        .map(p ->
          Map.of(
            "id",
            p.id(),
            "name",
            p.name(),
            "sku",
            p.sku(),
            "stock",
            p.stock(),
            "threshold",
            p.lowStockThreshold()
          )
        )
        .toList()
    );
  }

  @PostMapping("/quote")
  @Transactional(readOnly = true)
  public List<Quote> quote(@Valid @RequestBody Reserve request) {
    var quantities = new TreeMap<Long, Integer>();
    request.items().forEach(i -> quantities.merge(i.productId(), i.quantity(), Integer::sum));
    return quantities
      .entrySet()
      .stream()
      .map(i -> {
        if (i.getValue() > 99) throw ApiException.bad("Maximum quantity per product is 99");
        var p = catalog.get(i.getKey(), false);
        if (p.stock() < i.getValue()) throw ApiException.conflict("Insufficient stock for " + p.name());
        return new Quote(
          p.id(),
          p.name(),
          p.sku(),
          p.images().isEmpty() ? "" : p.images().getFirst(),
          p.price(),
          i.getValue()
        );
      })
      .toList();
  }
}
