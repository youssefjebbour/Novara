package com.novara.api;
import com.novara.service.SupportService;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController
public class SupportController{
 private final SupportService service;public SupportController(SupportService service){this.service=service;}
 public record Create(@NotBlank @Size(max=160) String subject,@NotBlank @Size(max=60) String category,Long orderId,@NotBlank @Size(max=5000) String body){}
 public record Reply(@NotBlank @Size(max=5000) String body,boolean internal){}
 public record Update(@NotBlank String status,@NotBlank String priority,Long assignedTo){}
 @GetMapping("/api/support") public Object mine(@AuthenticationPrincipal Identity u){return service.list(u.userId());}
 @PostMapping("/api/support") public Object create(@AuthenticationPrincipal Identity u,@Valid @RequestBody Create r){return Map.of("id",service.create(u.userId(),r.subject(),r.category(),r.orderId(),r.body()));}
 @GetMapping("/api/support/{id}") public Object detail(@AuthenticationPrincipal Identity u,@PathVariable long id){return service.detail(id,u.userId());}
 @PostMapping("/api/support/{id}/messages") public void reply(@AuthenticationPrincipal Identity u,@PathVariable long id,@Valid @RequestBody Reply r){service.reply(id,u.userId(),false,r.internal(),r.body());}
 @GetMapping("/api/admin/support") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public Object all(){return service.list(null);}
 @GetMapping("/api/admin/support/{id}") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public Object adminDetail(@PathVariable long id){return service.detail(id,null);}
 @PostMapping("/api/admin/support/{id}/messages") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public void adminReply(@AuthenticationPrincipal Identity u,@PathVariable long id,@Valid @RequestBody Reply r){service.reply(id,u.userId(),true,r.internal(),r.body());}
 @PatchMapping("/api/admin/support/{id}") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','STAFF')") public void update(@PathVariable long id,@Valid @RequestBody Update r){service.update(id,r.status(),r.priority(),r.assignedTo());}
}
