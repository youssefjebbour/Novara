package com.novara.remote;

import com.novara.domain.Model.*;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class UserDirectory {

  private final UserClient client;

  public UserDirectory(UserClient c) {
    client = c;
  }

  public Optional<User> findById(Long id) {
    var u = client.user(id);
    User v = new User();
    v.id = u.id();
    v.name = u.name();
    v.email = u.email();
    v.phone = u.phone();
    v.role = Role.valueOf(u.role());
    v.active = u.active();
    v.createdAt = u.createdAt();
    return Optional.of(v);
  }
}
