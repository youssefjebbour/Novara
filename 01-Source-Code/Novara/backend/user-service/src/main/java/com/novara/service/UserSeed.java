package com.novara.service;

import com.novara.domain.Model.Role;
import com.novara.domain.Repositories.Users;
import com.novara.security.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class UserSeed implements ApplicationRunner {

  private final Users users;
  private final AuthService auth;
  private final boolean enabled;
  private final String password;

  public UserSeed(
    Users u,
    AuthService a,
    @Value("${app.seed}") boolean e,
    @Value("${app.demo-password}") String p
  ) {
    users = u;
    auth = a;
    enabled = e;
    password = p;
  }

  @Transactional
  public void run(ApplicationArguments a) {
    if (!enabled || users.count() > 0) return;
    if (password.length() < 10) throw new IllegalArgumentException("Set DEMO_PASSWORD");
    auth.createUser("Alex Morgan", "admin@novara.demo", password, Role.ADMIN);
    auth.createUser("Jordan Lee", "manager@novara.demo", password, Role.MANAGER);
    auth.createUser("Sam Rivera", "staff@novara.demo", password, Role.STAFF);
    auth.createUser("Jamie Chen", "customer@novara.demo", password, Role.CUSTOMER);
    for (String n : java.util.List.of(
      "Olivia Bennett",
      "Noah Williams",
      "Amelia Park",
      "Ethan Brooks",
      "Sofia Martinez",
      "Lucas Taylor",
      "Mia Thompson"
    ))
      auth.createUser(n, n.toLowerCase().replace(" ", ".") + "@example.test", password, Role.CUSTOMER);
  }
}
