package com.novara.api;

import com.novara.common.InternalContracts.*;
import com.novara.domain.Model.Role;
import com.novara.domain.Repositories.Users;
import com.novara.security.AuthService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal")
public class InternalController {

  private final AuthService auth;
  private final Users users;

  public InternalController(AuthService a, Users u) {
    auth = a;
    users = u;
  }

  @PostMapping("/identity/verify")
  public Identity verify(@RequestBody String token) {
    try {
      var i = auth.verify(token);
      return new Identity(i.userId(), i.sessionId(), i.role().name());
    } catch (io.jsonwebtoken.JwtException | IllegalArgumentException e) {
      throw ApiException.unauthorized();
    }
  }

  @GetMapping("/users/{id}")
  public UserInfo user(@PathVariable Long id) {
    var u = users.findById(id).orElseThrow(() -> ApiException.missing("User"));
    if (!u.active) throw ApiException.denied();
    return new UserInfo(u.id, u.name, u.email, u.phone, u.role.name(), u.active, u.createdAt);
  }

  @GetMapping("/users/customer-count")
  public long count() {
    return users.countByRole(Role.CUSTOMER);
  }
}
