package com.novara.assistant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.novara.api.ApiException;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class AssistantServiceTest {

  ConversationStore store = mock(ConversationStore.class);
  BusinessContext context = mock(BusinessContext.class);
  GroqClient groq = mock(GroqClient.class);
  AssistantService assistant = new AssistantService(store, context, groq);
  ConversationStore.Submission submission = new ConversationStore.Submission(
    "request",
    new ConversationStore.Message(7, "user", "How many orders?", "pending", null, 30, Instant.now()),
    false,
    "attempt"
  );

  void prepare() {
    when(store.begin(1, "chat", "request", "How many orders?", 30, null)).thenReturn(submission);
    when(store.context("chat", 7)).thenReturn(List.of());
    when(context.snapshot(30)).thenReturn("{\"totalOrders\":17,\"revenue\":68.5}");
  }

  @Test
  void savesBeforeProviderAndIncludesRealContext() {
    prepare();
    when(groq.complete(anyList())).thenReturn("17 orders in the last 30 days.");
    assistant.send(1, "chat", "request", "How many orders?", 30, null);
    var order = inOrder(store, context, groq);
    order.verify(store).begin(1, "chat", "request", "How many orders?", 30, null);
    order.verify(store).context("chat", 7);
    order.verify(context).snapshot(30);
    ArgumentCaptor<List<Map<String, String>>> request = ArgumentCaptor.forClass(List.class);
    order.verify(groq).complete(request.capture());
    assertTrue(request.getValue().get(1).get("content").contains("\"totalOrders\":17"));
    assertEquals("user", request.getValue().getLast().get("role"));
    order.verify(store).finish(1, "chat", submission, "17 orders in the last 30 days.", null);
  }

  @Test
  void rateLimitedProviderKeepsUserMessageAndMarksFailure() {
    prepare();
    when(groq.complete(anyList())).thenThrow(new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Please retry"));
    assertEquals(
      HttpStatus.TOO_MANY_REQUESTS,
      assertThrows(ApiException.class, () ->
        assistant.send(1, "chat", "request", "How many orders?", 30, null)
      ).status
    );
    verify(store).finish(1, "chat", submission, null, "Please retry");
  }

  @Test
  void unavailableBusinessDataIsNotInvented() {
    prepare();
    when(context.snapshot(30)).thenThrow(new RuntimeException("database down"));
    assertEquals(
      HttpStatus.SERVICE_UNAVAILABLE,
      assertThrows(ApiException.class, () ->
        assistant.send(1, "chat", "request", "How many orders?", 30, null)
      ).status
    );
    verifyNoInteractions(groq);
    verify(store).finish(eq(1L), eq("chat"), eq(submission), isNull(), contains("Business data"));
  }

  @Test
  void completedRequestIsIdempotent() {
    when(store.begin(1, "chat", "request", "How many orders?", 30, null)).thenReturn(
      new ConversationStore.Submission("request", submission.message(), true, null)
    );
    assistant.send(1, "chat", "request", "How many orders?", 30, null);
    verifyNoInteractions(context, groq);
    verify(store).detail(1, "chat", null);
  }

  @Test
  void continuationIncludesPreviousMessagesAndNewSnapshot() {
    prepare();
    when(store.context("chat", 7)).thenReturn(
      List.of(
        new ConversationStore.Message(1, "user", "What sold?", "completed", null, 7, Instant.now()),
        new ConversationStore.Message(2, "assistant", "Old answer", "completed", null, 7, Instant.now())
      )
    );
    when(groq.complete(anyList())).thenReturn("Current answer");
    assistant.send(1, "chat", "request", "How many orders?", 30, null);
    ArgumentCaptor<List<Map<String, String>>> request = ArgumentCaptor.forClass(List.class);
    verify(groq).complete(request.capture());
    assertEquals(
      List.of("system", "user", "assistant", "system", "user"),
      request
        .getValue()
        .stream()
        .map(m -> m.get("role"))
        .toList()
    );
  }
}
