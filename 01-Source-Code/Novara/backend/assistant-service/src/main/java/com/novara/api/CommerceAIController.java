package com.novara.api;
import com.novara.assistant.*;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController
@RequestMapping("/api/ai")
public class CommerceAIController{
 private final CommerceAI ai;
 public CommerceAIController(CommerceAI ai){this.ai=ai;}
 private void access(Identity user,String feature){if(!Set.of("support","recommendations","forecast","marketing").contains(feature))throw ApiException.bad("Unknown feature");boolean customer=Set.of("support","recommendations").contains(feature);if(customer?!user.role().name().equals("CUSTOMER"):!user.role().name().equals("ADMIN"))throw ApiException.denied();}
 @GetMapping("/{feature}/conversations") public Object list(@AuthenticationPrincipal Identity user,@PathVariable String feature){access(user,feature);return ai.list(user.userId(),feature);}
 @PostMapping("/{feature}/conversations") public Object create(@AuthenticationPrincipal Identity user,@PathVariable String feature){access(user,feature);return ai.create(user.userId(),feature);}
 @GetMapping("/{feature}/conversations/{id}") public Object detail(@AuthenticationPrincipal Identity user,@PathVariable String feature,@PathVariable UUID id){access(user,feature);return ai.detail(user.userId(),feature,id.toString());}
 public record Send(@NotBlank @Size(max=2000) String content,@NotNull UUID requestId,Long productId,@Size(max=40) String tone,@Size(max=40) String language){}
 @PostMapping("/{feature}/conversations/{id}/messages") public Object send(@AuthenticationPrincipal Identity user,@PathVariable String feature,@PathVariable UUID id,@Valid @RequestBody Send r){access(user,feature);return ai.send(user.userId(),feature,id.toString(),r.requestId().toString(),r.content(),r.productId(),r.tone(),r.language());}
 @GetMapping("/marketing/drafts") public Object drafts(@AuthenticationPrincipal Identity user){access(user,"marketing");return ai.drafts(user.userId());}
 public record Draft(@NotNull @Positive Long productId,@NotBlank @Size(max=150) String title,@NotBlank @Size(max=20000) String content){}
 @PostMapping("/marketing/drafts") public void draft(@AuthenticationPrincipal Identity user,@Valid @RequestBody Draft d){access(user,"marketing");ai.draft(user.userId(),d.productId(),d.title(),d.content());}
}
