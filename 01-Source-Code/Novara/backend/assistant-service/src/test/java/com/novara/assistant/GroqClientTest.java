package com.novara.assistant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.ApiException;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GroqClientTest {

  HttpClient http = mock(HttpClient.class);
  HttpResponse<String> response = mock(HttpResponse.class);
  GroqClient client = new GroqClient(
    "test-secret",
    "openai/gpt-oss-120b",
    "https://api.groq.com/openai/v1",
    new ObjectMapper(),
    http
  );
  List<Map<String, String>> messages = List.of(Map.of("role", "user", "content", "Orders?"));

  void respond(int status, String body) throws Exception {
    when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    when(response.statusCode()).thenReturn(status);
    when(response.body()).thenReturn(body);
  }

  @Test
  void rateLimitsAreSafeAndNeverAutomaticallyRetried() throws Exception {
    respond(429, "private upstream diagnostic test-secret");
    var error = assertThrows(ApiException.class, () -> client.complete(messages));
    assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.status);
    assertFalse(error.getMessage().contains("test-secret"));
    verify(http, times(1)).send(any(), any());
  }

  @Test
  void malformedAndEmptyResponsesFailWithoutLeakingPayloads() throws Exception {
    for (String body : List.of(
      "not-json test-secret",
      "{}",
      "{\"choices\":[{\"message\":{\"content\":\"\"}}]}"
    )) {
      respond(200, body);
      var error = assertThrows(ApiException.class, () -> client.complete(messages));
      assertEquals(HttpStatus.BAD_GATEWAY, error.status);
      assertFalse(error.getMessage().contains("test-secret"));
    }
  }

  @Test
  void timeoutIsRecoverable() throws Exception {
    when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(
      new HttpTimeoutException("private transport details")
    );
    assertEquals(
      HttpStatus.BAD_GATEWAY,
      assertThrows(ApiException.class, () -> client.complete(messages)).status
    );
  }

  @Test
  void validTruncatedAnswerIsLabelled() throws Exception {
    respond(
      200,
      "{\"choices\":[{\"message\":{\"content\":\"Three orders.\"},\"finish_reason\":\"length\"}]}"
    );
    assertTrue(client.complete(messages).contains("Response reached its length limit"));
  }
}
