package com.novara.api;
import com.novara.service.LoyaltyService;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController public class LoyaltyController{
 private final LoyaltyService service;public LoyaltyController(LoyaltyService service){this.service=service;}
 @GetMapping("/api/loyalty") public Object mine(@AuthenticationPrincipal Identity u){return service.account(u.userId());}
 public record Redeem(@Min(100) int points,@NotNull UUID requestId){}
 @PostMapping("/api/loyalty/redeem") public Object redeem(@AuthenticationPrincipal Identity u,@Valid @RequestBody Redeem r){return service.redeem(u.userId(),r.points(),r.requestId().toString());}
 @GetMapping("/api/admin/loyalty") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") public Object all(){return service.all();}
}
