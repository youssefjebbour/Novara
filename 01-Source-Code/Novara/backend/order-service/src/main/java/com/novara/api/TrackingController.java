package com.novara.api;
import com.novara.service.ShipmentTrackingService;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController public class TrackingController{
 private final ShipmentTrackingService service;public TrackingController(ShipmentTrackingService service){this.service=service;}
 @GetMapping("/api/tracking") public Object mine(@AuthenticationPrincipal Identity u){return service.mine(u.userId());}
 @GetMapping("/api/tracking/{id}") public Object timeline(@AuthenticationPrincipal Identity u,@PathVariable long id){return service.timeline(id,u.userId());}
 @GetMapping("/api/admin/shipments/{id}/timeline") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public Object admin(@PathVariable long id){return service.timeline(id,null);}
 public record Event(@NotBlank String status,@NotBlank @Size(max=500) String note){}
 @PostMapping("/api/admin/shipments/{id}/events") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public void update(@PathVariable long id,@AuthenticationPrincipal Identity u,@Valid @RequestBody Event e){service.progress(id,e.status(),e.note(),u.userId());}
}
