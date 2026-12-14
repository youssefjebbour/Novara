package com.novara.api;

import com.novara.domain.Repositories.Sessions;
import com.novara.security.AuthService.Identity;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me/sessions")
public class SessionController {

  private final Sessions sessions;

  public SessionController(Sessions sessions) {
    this.sessions = sessions;
  }

  public record SessionView(Long id, Instant createdAt, Instant expiresAt, boolean current) {}

  @GetMapping
  @Transactional(readOnly = true)
  public List<SessionView> list(@AuthenticationPrincipal Identity identity) {
    return sessions
      .findByUserIdAndRevokedFalse(identity.userId())
      .stream()
      .filter(s -> s.expiresAt.isAfter(Instant.now()))
      .map(s -> new SessionView(s.id, s.createdAt, s.expiresAt, s.id.equals(identity.sessionId())))
      .toList();
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  @Transactional
  public void revoke(@PathVariable Long id, @AuthenticationPrincipal Identity identity) {
    var session = sessions.findById(id).orElseThrow(() -> ApiException.missing("Session"));
    if (!session.user.id.equals(identity.userId())) throw ApiException.missing("Session");
    session.revoked = true;
  }
}
