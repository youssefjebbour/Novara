package com.novara.security;

import com.novara.domain.Model.Role;
import com.novara.remote.UserClient;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

  private final UserClient client;

  public AuthService(UserClient c) {
    client = c;
  }

  public record Identity(Long userId, Long sessionId, Role role) {}

  public Identity verify(String token) {
    var i = client.verify(token);
    return new Identity(i.userId(), i.sessionId(), Role.valueOf(i.role()));
  }

  public static String hash(String v) {
    try {
      return java.util.HexFormat.of().formatHex(
        java.security.MessageDigest.getInstance("SHA-256").digest(
          v.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        )
      );
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
