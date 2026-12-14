package com.novara.api;

import com.novara.security.AuthService.Identity;
import com.novara.service.ReceiptService;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class ReceiptController {

  private final ReceiptService receipts;

  public ReceiptController(ReceiptService receipts) {
    this.receipts = receipts;
  }

  @GetMapping("/api/receipts")
  public java.util.List<java.util.Map<String, Object>> list(@AuthenticationPrincipal Identity id) {
    return receipts.list(id.userId());
  }

  @GetMapping("/api/returns/{applicationId}/receipt")
  public ResponseEntity<byte[]> refund(
    @PathVariable long applicationId,
    @AuthenticationPrincipal Identity id
  ) {
    return ResponseEntity.ok()
      .contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=novara-refund-" + applicationId + ".pdf")
      .body(receipts.refund(applicationId, id.userId()));
  }

  @GetMapping("/api/orders/{orderId}/receipt")
  public ResponseEntity<byte[]> receipt(@PathVariable long orderId, @AuthenticationPrincipal Identity id) {
    return ResponseEntity.ok()
      .contentType(MediaType.APPLICATION_PDF)
      .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=novara-receipt-" + orderId + ".pdf")
      .body(receipts.receipt(orderId, id.userId()));
  }
}
