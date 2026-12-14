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

  private final PeopleService people;

  public AdminController(PeopleService p) {
    people = p;
  }

  @GetMapping("/customers")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public com.novara.common.PageEnvelope<UserView> customers(
    @RequestParam(required = false) String q,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "15") int size
  ) {
    return people.list(q, Role.CUSTOMER, page, size);
  }

  @GetMapping("/users")
  @PreAuthorize("hasRole('ADMIN')")
  public com.novara.common.PageEnvelope<UserView> users(
    @RequestParam(required = false) String q,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "20") int size
  ) {
    return people.list(q, null, page, size);
  }

  @PostMapping("/users")
  @PreAuthorize("hasRole('ADMIN')")
  @ResponseStatus(HttpStatus.CREATED)
  public UserView createUser(@Valid @RequestBody Requests.UserInput r) {
    return people.create(r);
  }

  @PatchMapping("/users/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  public UserView user(
    @PathVariable Long id,
    @Valid @RequestBody Requests.UserUpdate r,
    @AuthenticationPrincipal Identity actor
  ) {
    return people.update(id, r, actor.userId());
  }
}
