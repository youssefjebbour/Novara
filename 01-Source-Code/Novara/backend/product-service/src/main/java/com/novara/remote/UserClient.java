package com.novara.remote;

import com.novara.common.InternalContracts.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "novara-user")
public interface UserClient {
  @PostMapping("/internal/identity/verify")
  Identity verify(@RequestBody String token);

  @GetMapping("/internal/users/{id}")
  UserInfo user(@PathVariable("id") Long id);

  @GetMapping("/internal/users/customer-count")
  long customerCount();
}
