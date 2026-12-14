package com.novara.api;
import com.novara.service.PromotionService;
import com.novara.security.AuthService.Identity;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController
public class PromotionController{
 private final PromotionService promotions;
 public PromotionController(PromotionService promotions){this.promotions=promotions;}
 @GetMapping("/api/promotions") public List<Map<String,Object>> customer(@AuthenticationPrincipal Identity id){return promotions.list(id.userId());}
 @GetMapping("/api/admin/promotions") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") public List<Map<String,Object>> all(){return promotions.list(null);}
 @PostMapping("/api/admin/promotions") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") public void create(@RequestBody PromotionService.Campaign c){promotions.save(c);}
 public record Active(boolean active){}
 @PatchMapping("/api/admin/promotions/{id}") @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") public void active(@PathVariable long id,@RequestBody Active a){promotions.active(id,a.active());}
}
