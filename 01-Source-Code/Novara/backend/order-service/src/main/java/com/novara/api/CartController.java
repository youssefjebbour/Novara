package com.novara.api;
import com.novara.service.CartService;
import com.novara.common.InternalContracts.Line;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController public class CartController{
 private final CartService service;public CartController(CartService service){this.service=service;}
 public record Save(@NotNull @Size(max=50) List<@Valid Line> items){}
 @GetMapping("/api/cart") public Object get(@AuthenticationPrincipal Identity u){return service.get(u.userId());}
 @PutMapping("/api/cart") public void save(@AuthenticationPrincipal Identity u,@Valid @RequestBody Save r){service.save(u.userId(),r.items());}
 @PostMapping("/api/cart/restore") public void restore(@AuthenticationPrincipal Identity u){service.restore(u.userId());}
 @GetMapping("/api/admin/cart-recovery") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") public Object admin(){return service.admin();}
}
