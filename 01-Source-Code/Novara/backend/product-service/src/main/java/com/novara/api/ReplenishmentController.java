package com.novara.api;
import com.novara.service.ReplenishmentService;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController @RequestMapping("/api/admin/replenishment") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
public class ReplenishmentController{
 private final ReplenishmentService service;public ReplenishmentController(ReplenishmentService service){this.service=service;}
 @GetMapping public Object overview(){return service.overview();}
 public record Supplier(@NotBlank @Size(max=150) String name,@NotBlank @Email @Size(max=254) String email,@Min(1) @Max(365) int leadDays){}
 public record Purchase(@Positive long supplierId,@Positive long productId,@Min(1) @Max(100000) int quantity){}
 public record State(@NotBlank String status){}
 public record Receipt(@Min(1) @Max(100000) int quantity){}
 public record Threshold(@Min(0) @Max(100000) int threshold){}
 @PostMapping("/suppliers") public void supplier(@Valid @RequestBody Supplier r){service.supplier(r.name(),r.email(),r.leadDays());}
 @PostMapping("/orders") public void create(@Valid @RequestBody Purchase r){service.create(r.supplierId(),r.productId(),r.quantity());}
 @PostMapping("/orders/{id}/status") public void transition(@PathVariable long id,@Valid @RequestBody State r){service.transition(id,r.status());}
 @PostMapping("/orders/{id}/receive") public void receive(@PathVariable long id,@AuthenticationPrincipal Identity u,@Valid @RequestBody Receipt r){service.receive(id,r.quantity(),u.userId());}
 @PutMapping("/thresholds/{id}") public void threshold(@PathVariable long id,@Valid @RequestBody Threshold r){service.threshold(id,r.threshold());}
}
