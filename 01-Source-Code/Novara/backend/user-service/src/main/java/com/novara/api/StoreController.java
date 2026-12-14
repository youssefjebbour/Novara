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

  private final PeopleService people;

  public StoreController(PeopleService p) {
    people = p;
  }

  @PostMapping("/newsletter")
  public Map<String, String> newsletter(@Valid @RequestBody Requests.Newsletter r) {
    people.subscribe(r.email());
    return Map.of("message", "You’re on the list. Thank you for subscribing.");
  }

  @GetMapping("/me")
  public UserView me(@AuthenticationPrincipal Identity id) {
    return people.profile(id.userId());
  }

  @PatchMapping("/me")
  public UserView profile(@AuthenticationPrincipal Identity id, @Valid @RequestBody Requests.Profile r) {
    return people.updateProfile(id.userId(), r);
  }
}
