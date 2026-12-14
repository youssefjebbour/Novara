package com.novara.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
public class GmailSender {

  private final String clientId, clientSecret, refreshToken;
  private final String namespace;
  private final ObjectMapper json;
  private final HttpClient http = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(10))
    .followRedirects(HttpClient.Redirect.NEVER)
    .build();

  public GmailSender(
    @Value("${GMAIL_CLIENT_ID:}") String clientId,
    @Value("${GMAIL_CLIENT_SECRET:}") String clientSecret,
    @Value("${GMAIL_REFRESH_TOKEN:}") String refreshToken,
    ObjectMapper json,
    @Value("${MAIL_MESSAGE_NAMESPACE:novara}") String namespace
  ) {
    this.clientId = clientId;
    this.clientSecret = clientSecret;
    this.refreshToken = refreshToken;
    this.json = json;
    if(!namespace.matches("[A-Za-z0-9-]{1,60}"))throw new IllegalArgumentException("Invalid mail message namespace");
    this.namespace=namespace;
  }

  public boolean configured() {
    return !clientId.isBlank() && !clientSecret.isBlank() && !refreshToken.isBlank();
  }

  public void send(long notificationId, String recipient, String subject, String html) {
    send(Long.toString(notificationId),recipient,subject,html);
  }

  public void send(String notificationId, String recipient, String subject, String html) {
    if (!configured()) throw new IllegalStateException("Gmail OAuth configuration is missing");
    try {
      String form =
        "grant_type=refresh_token&client_id=" +
        encode(clientId) +
        "&client_secret=" +
        encode(clientSecret) +
        "&refresh_token=" +
        encode(refreshToken);
      var auth = http.send(
        HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
          .timeout(Duration.ofSeconds(20))
          .header("Content-Type", "application/x-www-form-urlencoded")
          .POST(HttpRequest.BodyPublishers.ofString(form))
          .build(),
        HttpResponse.BodyHandlers.ofString()
      );
      if (auth.statusCode() != 200) {
        String code=json.readTree(auth.body()).path("error").asText();
        throw new IllegalStateException("Gmail OAuth refresh rejected (HTTP "+auth.statusCode()+")"+("invalid_grant".equals(code)?": invalid_grant; renew Gmail authorization":""));
      }
      String token = json.readTree(auth.body()).path("access_token").asText();
      String messageId = namespace + "-notification-" + notificationId + "@novara.local";
      var search = request(
        token,
        "https://gmail.googleapis.com/gmail/v1/users/me/messages?q=" +
          encode("in:sent rfc822msgid:" + messageId),
        null
      );
      if (json.readTree(search).path("messages").size() > 0) return;
      String sender = json
        .readTree(request(token, "https://gmail.googleapis.com/gmail/v1/users/me/profile", null))
        .path("emailAddress")
        .asText();
      var message = new MimeMessage(Session.getInstance(new Properties()));
      var helper = new MimeMessageHelper(message, "UTF-8");
      helper.setFrom(sender, "NOVARA Smart Commerce");
      helper.setTo(recipient);
      helper.setSubject(subject);
      helper.setText(html, true);
      message.saveChanges();
      message.setHeader("Message-ID", "<" + messageId + ">");
      var bytes = new ByteArrayOutputStream();
      message.writeTo(bytes);
      request(
        token,
        "https://gmail.googleapis.com/gmail/v1/users/me/messages/send",
        json.writeValueAsString(
          Map.of("raw", Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray()))
        )
      );
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Gmail request interrupted");
    } catch (IllegalStateException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("Gmail request failed; delivery will be reconciled before retry");
    }
  }

  private String request(String token, String url, String body) throws Exception {
    var builder = HttpRequest.newBuilder(URI.create(url))
      .timeout(Duration.ofSeconds(20))
      .header("Authorization", "Bearer " + token);
    if (body != null) builder
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body));
    var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() / 100 != 2) throw new IllegalStateException(
      "Gmail API rejected the request (HTTP " + response.statusCode() + ")"
    );
    return response.body();
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
