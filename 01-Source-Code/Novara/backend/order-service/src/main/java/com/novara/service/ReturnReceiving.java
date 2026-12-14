package com.novara.service;

import com.novara.api.ApiException;
import com.novara.common.InternalContracts.*;
import com.novara.remote.ProductClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class ReturnReceiving {
  private final JdbcTemplate db;
  private final ProductClient products;
  public ReturnReceiving(JdbcTemplate db,ProductClient products){this.db=db;this.products=products;}
  @Transactional
  public void accept(long id,long actor,String note){
    var rows=db.queryForList("SELECT * FROM return_applications WHERE id=? FOR UPDATE",id);
    if(rows.isEmpty())throw ApiException.missing("Return application");
    var r=rows.getFirst();
    if(!Set.of("APPROVED","REFUND_FAILED","REFUNDED").contains(r.get("status")))throw ApiException.conflict("Only an approved return can be received");
    if(!"NOT_RECEIVED".equals(r.get("stock_receipt_status")))return;
    db.update("UPDATE return_applications SET stock_receipt_status='PENDING',received_by=? WHERE id=?",actor,id);
    db.update("INSERT INTO return_history(application_id,status,actor_id,note,correlation_id,created_at) VALUES(?,'GOODS_ACCEPTED',?,?,?,UTC_TIMESTAMP(6))",id,actor,note,org.slf4j.MDC.get("correlationId"));
  }
  @Scheduled(fixedDelayString="${app.returns.receiving-delay-ms:15000}")
  public void reconcile(){
    for(var row:db.queryForList("SELECT id,order_id,received_by FROM return_applications WHERE stock_receipt_status='PENDING' ORDER BY id LIMIT 20")){
      long id=((Number)row.get("id")).longValue();
      try{
        var items=db.query("SELECT oi.product_id,SUM(ri.quantity) quantity FROM return_items ri JOIN order_items oi ON oi.id=ri.order_item_id WHERE ri.application_id=? GROUP BY oi.product_id ORDER BY oi.product_id",(rs,n)->new Line(rs.getLong(1),rs.getInt(2)),id);
        products.receive("return-"+id,new StockReceipt(items,((Number)row.get("received_by")).longValue(),"Return receiving staff",((Number)row.get("order_id")).longValue()));
        db.update("UPDATE return_applications SET stock_receipt_status='RECEIVED',stock_receipt_error=NULL WHERE id=?",id);
      }catch(RuntimeException e){db.update("UPDATE return_applications SET stock_receipt_error='Inventory receipt pending; automatic retry scheduled' WHERE id=?",id);}
    }
  }
}
