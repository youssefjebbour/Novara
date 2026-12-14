package com.novara.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.*;
import com.novara.api.*;
import com.novara.api.Views.*;
import com.novara.domain.Model.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

class PayPalServiceTest {
  final ObjectMapper json = new ObjectMapper();
  JdbcTemplate db; PayPalClient client; OrderService orders; PayPalService service;
  Map<String,Object> row; OrderView order;
  final String orderJson = """
    {"id":"PAYPAL01","intent":"CAPTURE","status":"APPROVED","purchase_units":[
     {"custom_id":"7","amount":{"currency_code":"USD","value":"24.95"}}]}
    """;
  @BeforeEach void setUp() {
    db = mock(JdbcTemplate.class); client = mock(PayPalClient.class); orders = mock(OrderService.class);
    OperationLocks locks = mock(OperationLocks.class);
    when(locks.acquire(anyString())).thenReturn(mock(OperationLocks.Guard.class));
    order = mock(OrderView.class); var payment = mock(PaymentView.class);
    when(order.payment()).thenReturn(payment); when(payment.method()).thenReturn(PaymentMethod.PAYPAL);
    when(payment.status()).thenReturn(PaymentStatus.PENDING); when(order.status()).thenReturn(OrderStatus.PENDING);
    when(order.total()).thenReturn(new BigDecimal("24.95")); when(order.number()).thenReturn("NV-TEST");
    when(orders.get(eq(7L), anyLong(), anyBoolean())).thenReturn(order);
    row = new HashMap<>(); row.put("provider_order_id", "PAYPAL01"); row.put("state", "CREATED");
    row.put("create_key", "create-key"); row.put("capture_key", "capture-key");
    row.put("created_at", Timestamp.from(Instant.now()));
    when(db.queryForList("SELECT * FROM paypal_checkouts WHERE order_id=?", 7L)).thenReturn(List.of(row));
    service = new PayPalService(db,client,orders,locks,mock(ApplicationContext.class),"http://localhost:15174");
  }
  JsonNode node(String value) throws Exception { return json.readTree(value); }
  JsonNode completed() throws Exception {
    return node(orderJson.replace("\"status\":\"APPROVED\"", "\"status\":\"COMPLETED\"")
      .replace("\"custom_id\":\"7\"", "\"payments\":{\"captures\":[{\"id\":\"CAPTURE01\",\"final_capture\":true}]},\"custom_id\":\"7\""));
  }
  @Test void callbackTokenMustBelongToThisOrder() {
    assertThrows(ApiException.class, () -> service.capture(7, 2, "ANOTHERORDER"));
    verifyNoInteractions(client);
  }
  @Test void approvalAloneNeverMarksOrderPaid() throws Exception {
    when(client.get("/v2/checkout/orders/PAYPAL01")).thenReturn(node(orderJson.replace("APPROVED", "CREATED")));
    service.capture(7, 2, "PAYPAL01");
    verify(client,never()).post(anyString(),any(),anyString());
    verify(orders,never()).recordPayPalCapture(anyLong(),anyString());
  }
  @Test void mismatchedAmountOrCurrencyIsRejected() throws Exception {
    assertThrows(ApiException.class, () -> PayPalService.verifyOrder(node(orderJson.replace("24.95", "0.01")),7,new BigDecimal("24.95")));
    assertThrows(ApiException.class, () -> PayPalService.verifyOrder(node(orderJson.replace("USD", "EUR")),7,new BigDecimal("24.95")));
    assertThrows(ApiException.class, () -> PayPalService.verifyOrder(node(orderJson.replace("\"7\"", "\"8\"")),7,new BigDecimal("24.95")));
  }
  @Test void completedProviderOrderIsReconciledWithoutAnotherCapture() throws Exception {
    when(client.get("/v2/checkout/orders/PAYPAL01")).thenReturn(completed());
    when(client.get("/v2/payments/captures/CAPTURE01")).thenReturn(node("""
      {"status":"COMPLETED","amount":{"currency_code":"USD","value":"24.95"},
       "supplementary_data":{"related_ids":{"order_id":"PAYPAL01"}}}
      """));
    service.capture(7,2,"PAYPAL01");
    verify(client,never()).post(anyString(),any(),anyString());
    verify(orders).recordPayPalCapture(7L,"CAPTURE01");
  }
  @Test void pendingProviderCaptureDoesNotBecomePaid() throws Exception {
    when(client.get("/v2/checkout/orders/PAYPAL01")).thenReturn(completed());
    when(client.get("/v2/payments/captures/CAPTURE01")).thenReturn(node("""
      {"status":"PENDING","amount":{"currency_code":"USD","value":"24.95"},
       "supplementary_data":{"related_ids":{"order_id":"PAYPAL01"}}}
      """));
    service.capture(7,2,"PAYPAL01");
    verify(orders,never()).recordPayPalCapture(anyLong(),anyString());
  }
  @Test void declinedCaptureIsRecordedAsFailed() throws Exception {
    when(client.get("/v2/checkout/orders/PAYPAL01")).thenReturn(node(orderJson));
    when(client.post(eq("/v2/checkout/orders/PAYPAL01/capture"), any(), eq("capture-key")))
      .thenThrow(new PayPalClient.ProviderException(422,"INSTRUMENT_DECLINED"));
    service.capture(7,2,"PAYPAL01");
    verify(orders).recordPayPalFailure(7L);
    verify(orders,never()).recordPayPalCapture(anyLong(),anyString());
  }
  @Test void uncertainCaptureAfterIdempotencyWindowIsNeverChargedAgain() throws Exception {
    row.put("state","CAPTURE_REQUESTED"); row.put("capture_started_at",Timestamp.from(Instant.now().minusSeconds(22000)));
    when(client.get("/v2/checkout/orders/PAYPAL01")).thenReturn(node(orderJson));
    assertThrows(ApiException.class, () -> service.capture(7,2,"PAYPAL01"));
    verify(client,never()).post(anyString(),any(),anyString());
  }
  @Test void providerErrorsNeverExposeResponseOrCredentials() {
    var e = new PayPalClient.ProviderException(500,"private-provider-detail");
    assertFalse(e.getMessage().contains("private-provider-detail"));
  }
  @Test void alreadyPaidOrderNeverCreatesAnotherPayPalOrder() {
    when(order.payment().status()).thenReturn(PaymentStatus.PAID);
    assertEquals("COMPLETED", service.start(7,2).status());
    verifyNoInteractions(client);
  }
  @Test void anotherCustomersOrderCannotTriggerProviderCalls() {
    when(orders.get(7L,99L,false)).thenThrow(ApiException.missing("Order"));
    assertThrows(ApiException.class, () -> service.start(7,99));
    verifyNoInteractions(client);
  }
  @Test void cancelledOrderCannotBeCaptured() {
    when(order.status()).thenReturn(OrderStatus.CANCELLED);
    assertThrows(ApiException.class, () -> service.capture(7,2,"PAYPAL01"));
    verifyNoInteractions(client);
  }
  @Test void mysqlLocalDateTimeSupportsExpiredCreationProtection() {
    row.remove("provider_order_id");
    row.put("created_at", java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).minusHours(7));
    assertThrows(ApiException.class, () -> service.start(7,2));
    verify(client,never()).post(anyString(),any(),anyString());
  }
  @Test void completedRefundRetryDoesNotRefundAgain() {
    row.put("capture_id", "CAPTURE01");
    Map<String,Object> refund = Map.of("amount",new BigDecimal("24.95"),"state","COMPLETED","provider_refund_id","REFUND01");
    when(db.queryForList("SELECT * FROM paypal_refunds WHERE operation_key=?", "return:1")).thenReturn(List.of(refund));
    when(db.queryForMap("SELECT * FROM paypal_refunds WHERE operation_key=?", "return:1")).thenReturn(refund);
    assertEquals("REFUND01",service.refundLocked(7,"return:1",new BigDecimal("24.95")));
    verifyNoInteractions(client);
  }
  @Test void pendingRefundIsRetrievedInsteadOfResubmitted() throws Exception {
    row.put("capture_id", "CAPTURE01");
    Map<String,Object> refund = Map.of("amount",new BigDecimal("24.95"),"state","PENDING","provider_refund_id","REFUND01");
    when(db.queryForList("SELECT * FROM paypal_refunds WHERE operation_key=?", "return:1")).thenReturn(List.of(refund));
    when(db.queryForMap("SELECT * FROM paypal_refunds WHERE operation_key=?", "return:1")).thenReturn(refund);
    when(client.get("/v2/payments/refunds/REFUND01")).thenReturn(node("""
      {"id":"REFUND01","status":"PENDING","amount":{"currency_code":"USD","value":"24.95"}}
      """));
    assertThrows(ApiException.class, () -> service.refundLocked(7,"return:1",new BigDecimal("24.95")));
    verify(client,never()).post(anyString(),any(),anyString());
  }
}
