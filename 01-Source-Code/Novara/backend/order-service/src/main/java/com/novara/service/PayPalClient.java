package com.novara.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.ApiException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Server-side Orders v2 client. Live endpoints and redirect following are deliberately disabled. */
@Component
public class PayPalClient {
  private static final String BASE = "https://api-m.sandbox.paypal.com";
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NEVER).build();
  private final ObjectMapper json;
  private final String clientId, secret;
  private String token;
  private long tokenExpires;

  public PayPalClient(ObjectMapper json, @Value("${PAYPAL_CLIENT_ID:}") String clientId,
      @Value("${PAYPAL_CLIENT_SECRET:}") String secret) {
    this.json = json; this.clientId = clientId; this.secret = secret;
  }

  public void requireConfigured() {
    if (clientId.isBlank() || secret.isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
        "PayPal Sandbox is not configured. Contact the store administrator.");
  }

  private synchronized String token() {
    requireConfigured();
    if (token != null && System.currentTimeMillis() < tokenExpires) return token;
    String basic = Base64.getEncoder().encodeToString((clientId + ":" + secret).getBytes(StandardCharsets.UTF_8));
    JsonNode response = send(HttpRequest.newBuilder(URI.create(BASE + "/v1/oauth2/token"))
        .header("Authorization", "Basic " + basic)
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials")));
    token = response.path("access_token").asText();
    if (token.isBlank()) throw unavailable();
    tokenExpires = System.currentTimeMillis() + Math.max(0, response.path("expires_in").asLong() - 60) * 1000;
    return token;
  }

  public JsonNode get(String path) { return request("GET", path, null, null); }
  public JsonNode post(String path, Object body, String key) { return request("POST", path, body, key); }

  private JsonNode request(String method, String path, Object body, String key) {
    for (int attempt = 0; attempt < 2; attempt++) {
      try {
        var builder = HttpRequest.newBuilder(URI.create(BASE + path))
            .header("Authorization", "Bearer " + token()).header("Accept", "application/json")
            .header("Content-Type", "application/json").header("Prefer", "return=representation");
        if (key != null) builder.header("PayPal-Request-Id", key);
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return send(builder);
      } catch (ProviderException e) {
        if (e.httpStatus == 401 && attempt == 0) { synchronized(this) { token = null; } continue; }
        throw e;
      } catch (java.io.IOException e) { throw unavailable(); }
    }
    throw unavailable();
  }

  private JsonNode send(HttpRequest.Builder builder) {
    try {
      var response = http.send(builder.timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());
      JsonNode data;
      try { data = json.readTree(response.body()); } catch (Exception ignored) { throw unavailable(); }
      if (response.statusCode() < 200 || response.statusCode() >= 300) {
        String issue = data.path("details").path(0).path("issue").asText("");
        // Never put raw provider responses, tokens, headers or credentials in exceptions/logs.
        throw new ProviderException(response.statusCode(), issue);
      }
      return data;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); throw unavailable();
    } catch (java.io.IOException e) { throw unavailable(); }
  }

  static ApiException unavailable() {
    return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
        "PayPal could not confirm this request yet. Check this order again; do not place a duplicate order.");
  }

  public static class ProviderException extends ApiException {
    final int httpStatus;
    final String issue;
    ProviderException(int status, String issue) {
      super(status == 422 ? HttpStatus.CONFLICT : HttpStatus.SERVICE_UNAVAILABLE,
          status == 422 ? "PayPal could not complete this payment. Check your order or choose another funding source in PayPal."
              : "PayPal is temporarily unavailable. Retry this same order.");
      this.httpStatus = status; this.issue = issue;
    }
  }
}
