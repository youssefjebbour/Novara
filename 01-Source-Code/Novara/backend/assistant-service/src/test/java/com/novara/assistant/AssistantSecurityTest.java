package com.novara.assistant;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.novara.api.AssistantController;
import com.novara.domain.Model.Role;
import com.novara.security.AuthService;
import com.novara.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
  controllers = AssistantController.class,
  properties = {
    "app.cors-origins=http://localhost:15175",
    "app.internal-token=test-internal-token",
    "spring.cloud.nacos.config.enabled=false",
    "spring.cloud.nacos.discovery.enabled=false",
    "spring.config.import=optional:classpath:none.yml",
  }
)
@Import(SecurityConfig.class)
@org.springframework.test.context.ContextConfiguration(
  classes = { AssistantController.class, SecurityConfig.class, com.novara.api.ErrorHandler.class }
)
class AssistantSecurityTest {

  @Autowired
  MockMvc mvc;

  @MockitoBean
  AuthService auth;

  @MockitoBean
  ConversationStore store;

  @MockitoBean
  AssistantService assistant;

  String base = "/api/admin/assistant/conversations";

  @Test
  void anonymousCannotReadOrWrite() throws Exception {
    mvc.perform(get(base)).andExpect(status().isUnauthorized());
    mvc.perform(post(base)).andExpect(status().isUnauthorized());
    verifyNoInteractions(store, assistant);
  }

  @Test
  void nonAdministratorsCannotUseAnyConversationAction() throws Exception {
    for (Role role : new Role[] { Role.CUSTOMER, Role.STAFF, Role.MANAGER }) {
      when(auth.verify("token")).thenReturn(new AuthService.Identity(2L, 3L, role));
      for (String method : new String[] { "GET", "POST", "PATCH", "DELETE" }) {
        mvc
          .perform(
            request(
              org.springframework.http.HttpMethod.valueOf(method),
              base + "/00000000-0000-0000-0000-000000000001"
            ).header("Authorization", "Bearer token")
          )
          .andExpect(status().isForbidden());
      }
    }
    verifyNoInteractions(store, assistant);
  }

  @Test
  void administratorIdentityComesFromAuthenticatedSession() throws Exception {
    when(auth.verify("token")).thenReturn(new AuthService.Identity(42L, 3L, Role.ADMIN));
    mvc.perform(get(base).header("Authorization", "Bearer token")).andExpect(status().isOk());
    verify(store).list(42, 0);
  }

  @Test
  void requestValidationRejectsEmptyOrOversizedMessages() throws Exception {
    when(auth.verify("token")).thenReturn(new AuthService.Identity(42L, 3L, Role.ADMIN));
    for (String content : new String[] { "", "x".repeat(2001) }) {
      mvc
        .perform(
          post(base + "/00000000-0000-0000-0000-000000000001/messages")
            .header("Authorization", "Bearer token")
            .contentType("application/json")
            .content(
              "{\"content\":\"" +
                content +
                "\",\"requestId\":\"00000000-0000-0000-0000-000000000002\",\"days\":30}"
            )
        )
        .andExpect(status().isBadRequest());
    }
    verifyNoInteractions(assistant);
  }
}
