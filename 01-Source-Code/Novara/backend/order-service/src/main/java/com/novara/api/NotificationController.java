package com.novara.api;

import com.novara.security.AuthService.Identity;
import com.novara.service.NotificationService;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class NotificationController {

  private final NotificationService notifications;

  public NotificationController(NotificationService notifications) {
    this.notifications = notifications;
  }

  @GetMapping("/api/admin/notifications")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public Map<String, Object> list(@RequestParam(required = false) String status) {
    return Map.of("configuration", notifications.configuration(), "content", notifications.list(status));
  }

  @PostMapping("/api/admin/notifications/{id}/retry")
  @PreAuthorize("hasRole('ADMIN')")
  public void retry(@PathVariable long id) {
    notifications.retry(id);
  }
  @PostMapping("/api/admin/notifications/{id}/send-test")
  @PreAuthorize("hasRole('ADMIN')")
  public void sendTest(@PathVariable long id){notifications.sendControlledTest(id);}

  public record Preference(boolean emailEnabled) {}

  @GetMapping("/api/notification-preferences")
  public Map<String, Object> preference(@AuthenticationPrincipal Identity id) {
    return notifications.preference(id.userId());
  }

  @PutMapping("/api/notification-preferences")
  public void preference(@AuthenticationPrincipal Identity id, @RequestBody Preference preference) {
    notifications.preference(id.userId(), preference.emailEnabled());
  }
}
