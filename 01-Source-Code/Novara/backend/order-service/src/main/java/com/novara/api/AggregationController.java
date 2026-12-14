package com.novara.api;

import com.novara.domain.Repositories.Addresses;
import com.novara.remote.UserDirectory;
import com.novara.security.AuthService.Identity;
import com.novara.service.*;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AggregationController {

  private final Addresses addresses;
  private final UserDirectory users;
  private final OrderService orders;

  public AggregationController(Addresses a, UserDirectory u, OrderService o) {
    addresses = a;
    users = u;
    orders = o;
  }

  @GetMapping("/me/addresses")
  @Transactional(readOnly = true)
  public List<Views.AddressView> addresses(@AuthenticationPrincipal Identity id) {
    return addressList(id.userId());
  }

  private List<Views.AddressView> addressList(Long id) {
    return addresses.findByUserIdOrderByCreatedAtDesc(id).stream().map(Views::address).limit(20).toList();
  }

  @GetMapping("/admin/customers/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Transactional(readOnly = true)
  public Map<String, Object> customer(@PathVariable Long id) {
    var u = users.findById(id).orElseThrow();
    if (u.role != com.novara.domain.Model.Role.CUSTOMER) throw ApiException.missing("Customer");
    return Map.of(
      "customer",
      Views.user(u),
      "addresses",
      addressList(id),
      "orders",
      orders.list(id, null, null, null, null, null, 0, 100, "createdAt,desc")
    );
  }
}
