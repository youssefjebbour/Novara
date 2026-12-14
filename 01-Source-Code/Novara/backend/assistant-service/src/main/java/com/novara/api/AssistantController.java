package com.novara.api;

import com.novara.assistant.*;
import com.novara.security.AuthService.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/assistant/conversations")
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AssistantController {

  private final ConversationStore store;
  private final AssistantService assistant;

  public AssistantController(ConversationStore store, AssistantService assistant) {
    this.store = store;
    this.assistant = assistant;
  }

  public record Rename(@NotBlank @Size(max = 120) String title) {}

  public record Send(
    @NotBlank @Size(max = 2000) String content,
    @NotNull UUID requestId,
    @Min(1) @Max(365) int days
  ) {}

  @GetMapping
  public List<ConversationStore.Conversation> list(
    @AuthenticationPrincipal Identity user,
    @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page
  ) {
    return store.list(user.userId(), page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ConversationStore.Conversation create(@AuthenticationPrincipal Identity user) {
    return store.create(user.userId());
  }

  @GetMapping("/{id}")
  public ConversationStore.Detail detail(
    @AuthenticationPrincipal Identity user,
    @PathVariable UUID id,
    @RequestParam(required = false) Long before
  ) {
    return store.detail(user.userId(), id.toString(), before);
  }

  @PatchMapping("/{id}")
  public ConversationStore.Conversation rename(
    @AuthenticationPrincipal Identity user,
    @PathVariable UUID id,
    @Valid @RequestBody Rename request
  ) {
    store.rename(user.userId(), id.toString(), request.title());
    return store.owned(user.userId(), id.toString());
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@AuthenticationPrincipal Identity user, @PathVariable UUID id) {
    store.delete(user.userId(), id.toString());
  }

  @DeleteMapping("/{id}/messages")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void clear(@AuthenticationPrincipal Identity user, @PathVariable UUID id) {
    store.clear(user.userId(), id.toString());
  }

  @PostMapping("/{id}/messages")
  public ConversationStore.Detail send(
    @AuthenticationPrincipal Identity user,
    @PathVariable UUID id,
    @Valid @RequestBody Send request
  ) {
    return assistant.send(
      user.userId(),
      id.toString(),
      request.requestId().toString(),
      request.content().strip(),
      request.days(),
      null
    );
  }

  @PostMapping("/{id}/messages/{messageId}/retry")
  public ConversationStore.Detail retry(
    @AuthenticationPrincipal Identity user,
    @PathVariable UUID id,
    @PathVariable long messageId
  ) {
    return assistant.send(user.userId(), id.toString(), null, null, 30, messageId);
  }
}
