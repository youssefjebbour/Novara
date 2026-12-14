package com.novara.assistant;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.ApiException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class GroqClient {

  private final String key, model;
  private final URI endpoint;
  private final ObjectMapper json;
  private final HttpClient http;

  @org.springframework.beans.factory.annotation.Autowired
  public GroqClient(
    @Value("${app.ai.api-key:}") String key,
    @Value("${app.ai.model}") String model,
    @Value("${app.ai.base-url}") String base,
    ObjectMapper json
  ) {
    this(
      key,
      model,
      base,
      json,
      HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()
    );
  }

  GroqClient(String key, String model, String base, ObjectMapper json, HttpClient http) {
    if (!base.equals("https://api.groq.com/openai/v1")) throw new IllegalArgumentException(
      "GROQ_BASE_URL must use the official Groq HTTPS endpoint"
    );
    this.key = key;
    this.model = model;
    this.json = json;
    this.http = http;
    endpoint = URI.create(base + "/chat/completions");
  }

  public String complete(List<Map<String, String>> messages) {
    if (key.isBlank()) throw new ApiException(
      HttpStatus.SERVICE_UNAVAILABLE,
      "The AI provider is not configured. Your message is saved; contact your administrator."
    );
    try {
      var body = new LinkedHashMap<String, Object>();
      body.put("model", model);
      body.put("messages", messages);
      body.put("temperature", 0.2);
      body.put("max_completion_tokens", 2048);
      if (model.startsWith("openai/gpt-oss-")) body.put("reasoning_effort", "low");
      var request = HttpRequest.newBuilder(endpoint)
        .timeout(Duration.ofSeconds(30))
        .header("Authorization", "Bearer " + key)
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
        .build();
      var response = http.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 429) throw new ApiException(
        HttpStatus.TOO_MANY_REQUESTS,
        "Groq's usage limit was reached. Your message is saved. Retry after your quota resets; daily limits may take longer."
      );
      if (response.statusCode() != 200) throw new ApiException(
        HttpStatus.BAD_GATEWAY,
        "The AI provider is temporarily unavailable. Your message is saved; please retry shortly."
      );
      var choice = json.readTree(response.body()).path("choices").path(0);
      String answer = choice.path("message").path("content").asText("").strip();
      if (answer.isEmpty()) throw new ApiException(
        HttpStatus.BAD_GATEWAY,
        "The AI returned an empty answer. Your message is saved; please retry."
      );
      if (answer.length() > 20000) throw new ApiException(
        HttpStatus.BAD_GATEWAY,
        "The AI response exceeded the size limit. Your message is saved; try a narrower question."
      );
      if (choice.path("finish_reason").asText().equals("length")) answer +=
        "\n\n[Response reached its length limit. Ask a follow-up for more detail.]";
      return answer;
    } catch (ApiException e) {
      throw e;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(
        HttpStatus.SERVICE_UNAVAILABLE,
        "The request was interrupted. Your message is saved; please retry."
      );
    } catch (Exception e) {
      // Never log provider bodies, authorization headers, or credentials.
      throw new ApiException(
        HttpStatus.BAD_GATEWAY,
        "The AI provider did not respond in time or returned an invalid answer. Your message is saved; please retry."
      );
    }
  }
}
