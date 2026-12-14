package com.novara.service;

import com.novara.remote.UserClient;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationServiceTest {
  final JdbcTemplate db=mock(JdbcTemplate.class);
  final GmailSender gmail=mock(GmailSender.class);
  final UserClient users=mock(UserClient.class);
  NotificationService service(boolean enabled,boolean live) {
    return new NotificationService(db,gmail,enabled,live,"controlled@gmail.com","http://localhost:15174",users,"2026-12-12T00:00:00Z");
  }
  Map<String,Object> work(String type,String recipient) {
    var row=new HashMap<String,Object>();
    row.put("id",1L);row.put("customer_id",8L);row.put("recipient",recipient);row.put("type",type);
    row.put("note","Your request <script>alert(1)</script>");row.put("target_path","/account/support");row.put("attempts",1);
    when(db.queryForList(startsWith("SELECT id FROM notifications"))).thenReturn(List.of(Map.of("id",1L)));
    when(db.update(startsWith("UPDATE notifications SET status='SENDING'"),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(eq("SELECT * FROM notifications WHERE id=?"),any(Object[].class))).thenReturn(row);
    when(db.queryForList(startsWith("SELECT email_enabled"),any(Object[].class))).thenReturn(List.of());
    return row;
  }
  @Test void pausedDeliveryMakesNoProviderRequests() {
    service(false,true).dispatch();verifyNoInteractions(gmail,db,users);
  }
  @Test void ticketWithoutOrderSendsEscapedContentAndCorrectLink() {
    work("TICKET_CREATED","customer@gmail.com");service(true,true).dispatch();
    verify(gmail).send(eq(1L),eq("customer@gmail.com"),eq("NOVARA · We received your support request"),argThat(body->body.contains("/account/support")&&body.contains("&lt;script&gt;")&&!body.contains("<script>")));
    verify(db).update(startsWith("UPDATE notifications SET status='SENT'"),eq("customer@gmail.com"),eq(1L));
  }
  @Test void controlledModeNeverUsesCustomerAddress() {
    work("TICKET_REPLY","customer@gmail.com");service(true,false).dispatch();
    verify(gmail).send(eq(1L),eq("controlled@gmail.com"),anyString(),anyString());
  }
  @Test void optedOutCustomerIsSkipped() {
    work("TICKET_CREATED","customer@gmail.com");
    when(db.queryForList(startsWith("SELECT email_enabled"),any(Object[].class))).thenReturn(List.of(Map.of("email_enabled",false)));
    service(true,true).dispatch();verifyNoInteractions(gmail);
  }
  @Test void restoredCartNeverGetsStaleReminder() {
    var row=work("CART_ABANDONED","customer@gmail.com");row.put("event_key","cart-reminder:old");
    when(db.queryForObject(startsWith("SELECT COUNT(*) FROM customer_carts"),eq(Long.class),any(Object[].class))).thenReturn(0L);
    service(true,true).dispatch();verifyNoInteractions(gmail);
  }
  @Test void providerFailureIsRetriedWithoutReportingSent() {
    work("TICKET_REPLY","customer@gmail.com");doThrow(new IllegalStateException("Provider unavailable")).when(gmail).send(anyLong(),anyString(),anyString(),anyString());
    service(true,true).dispatch();
    verify(db).update(startsWith("UPDATE notifications SET status=?,error=?"),eq("RETRY"),eq("Provider unavailable"),eq(120),eq(1L));
    verify(db,never()).update(startsWith("UPDATE notifications SET status='SENT'"),any(Object[].class));
  }
  @Test void demoAddressesCannotReceiveLiveMail() {
    for(String email:List.of("customer@novara.demo","test@example.com","test@shop.test","bad","test@local.invalid"))assertFalse(NotificationService.deliverable(email));
    assertTrue(NotificationService.deliverable("customer@gmail.com"));
    work("TICKET_CREATED","customer@novara.demo");service(true,true).dispatch();verifyNoInteractions(gmail);
  }
}
