package com.novara;

import com.novara.service.ReceiptService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReceiptServiceTest {
  @Test void longReceiptsKeepEveryItemAndTotals()throws Exception{
    var lines=new ArrayList<String>();
    for(int i=1;i<=50;i++)lines.add("Catalog product "+i+" x 2 at USD 12.99");
    lines.add("TOTAL PAID: USD 1299.00");
    byte[] pdf=ReceiptService.render("PAYMENT RECEIPT",lines);
    try(var document=Loader.loadPDF(pdf)){
      assertTrue(document.getNumberOfPages()>1);
      String text=new PDFTextStripper().getText(document);
      for(int i=1;i<=50;i++)assertTrue(text.contains("Catalog product "+i+" x 2"));
      assertTrue(text.contains("TOTAL PAID: USD 1299.00"));
    }
  }
  @Test void unusualCustomerTextCannotBreakThePdf(){
    assertDoesNotThrow(()->ReceiptService.render("PAYMENT RECEIPT",List.of("Customer: 李明 😀","Long item "+"x".repeat(500))));
  }
}
