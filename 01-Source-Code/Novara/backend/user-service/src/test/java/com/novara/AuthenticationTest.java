package com.novara;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.novara.api.*;
import com.novara.domain.Model.*;
import com.novara.domain.Repositories.*;
import com.novara.security.AuthService;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthenticationTest {

  Users users;
  Sessions sessions;
  AuthService auth;
  User user;
  Map<Long, Session> store;

  @BeforeEach
  void setup() {
    users = mock(Users.class);
    sessions = mock(Sessions.class);
    store = new HashMap<>();
    auth = new AuthService(users, sessions, new BCryptPasswordEncoder(4), "x".repeat(64));
    user = new User();
    user.id = 7L;
    user.email = "customer@test.invalid";
    user.name = "Test buyer";
    user.role = Role.CUSTOMER;
    user.passwordHash = new BCryptPasswordEncoder(4).encode("TestPassword!2026");
    when(users.findByEmail(user.email)).thenReturn(Optional.of(user));
    when(sessions.save(any())).thenAnswer(a -> {
      Session s = a.getArgument(0);
      s.id = (long) store.size() + 1;
      store.put(s.id, s);
      return s;
    });
    when(sessions.findById(any())).thenAnswer(a -> Optional.ofNullable(store.get(a.getArgument(0))));
    when(sessions.findByRefreshHash(any())).thenAnswer(a ->
      store
        .values()
        .stream()
        .filter(s -> s.refreshHash.equals(a.getArgument(0)))
        .findFirst()
    );
  }

  @Test
  void issuedJwtUsesLiveSessionAndCurrentRole() {
    var t = auth.login(new Requests.Login(user.email, "TestPassword!2026"));
    assertEquals(7L, auth.verify(t.accessToken()).userId());
    user.role = Role.MANAGER;
    assertEquals(Role.MANAGER, auth.verify(t.accessToken()).role());
    user.active = false;
    assertThrows(ApiException.class, () -> auth.verify(t.accessToken()));
  }

  @Test
  void rotationRevokesOldAccessAndRefreshTokens() {
    var t = auth.login(new Requests.Login(user.email, "TestPassword!2026"));
    var next = auth.refresh(t.refreshToken());
    assertThrows(ApiException.class, () -> auth.verify(t.accessToken()));
    assertThrows(ApiException.class, () -> auth.refresh(t.refreshToken()));
    assertEquals(7L, auth.verify(next.accessToken()).userId());
    assertNotEquals(next.refreshToken(), store.get(2L).refreshHash);
  }

  @Test
  void logoutImmediatelyRevokesAccess() {
    var t = auth.login(new Requests.Login(user.email, "TestPassword!2026"));
    auth.logout(t.refreshToken());
    assertThrows(ApiException.class, () -> auth.verify(t.accessToken()));
  }

  @Test
  void expiredSessionFailsClosed() {
    var t = auth.login(new Requests.Login(user.email, "TestPassword!2026"));
    store.get(1L).expiresAt = Instant.now().minusSeconds(1);
    assertThrows(ApiException.class, () -> auth.verify(t.accessToken()));
  }

  @Test
  void invalidPasswordDoesNotCreateSession() {
    assertThrows(ApiException.class, () -> auth.login(new Requests.Login(user.email, "bad")));
    verify(sessions, never()).save(any());
  }

  @Test
  void bcryptByteLimitIsEnforced() {
    assertThrows(ApiException.class, () ->
      auth.createUser("Test", "unique@test.invalid", "界".repeat(30), Role.CUSTOMER)
    );
  }
}
