package com.novara.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.ApiException;
import com.novara.common.InternalContracts.Line;
import com.novara.remote.ProductClient;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service public class CartService{
 private final JdbcTemplate db;private final ProductClient products;private final ObjectMapper json;private final int minutes;private final NotificationEvents mail;
 public CartService(JdbcTemplate db,ProductClient products,ObjectMapper json,@Value("${CART_ABANDONED_MINUTES:60}") int minutes,NotificationEvents mail){this.mail=mail;this.db=db;this.products=products;this.json=json;this.minutes=Math.max(1,minutes);}
 @Transactional public void save(long owner,List<Line> items){if(items.size()>50)throw ApiException.bad("Cart limit is 50 products");var ids=new HashSet<Long>();for(var i:items)if(!ids.add(i.productId()))throw ApiException.bad("Duplicate cart product");var catalog=new HashMap<Long,Map<String,Object>>();for(var p:products.batch(items.stream().map(Line::productId).toList()))catalog.put(((Number)p.get("id")).longValue(),p);BigDecimal value=BigDecimal.ZERO;for(var i:items){var p=catalog.get(i.productId());if(p==null||!Boolean.TRUE.equals(p.get("active")))throw ApiException.bad("Cart product is unavailable");value=value.add(new BigDecimal(p.get("price").toString()).multiply(BigDecimal.valueOf(i.quantity())));}try{String payload=json.writeValueAsString(items);db.update("INSERT INTO customer_carts(customer_id,items_json,value) VALUES(?,?,?) ON DUPLICATE KEY UPDATE items_json=VALUES(items_json),value=VALUES(value),recovered_at=IF(status='ABANDONED',UTC_TIMESTAMP(6),recovered_at),status=IF(status='ABANDONED','RECOVERED','ACTIVE'),updated_at=UTC_TIMESTAMP(6),converted_order_id=NULL,reminder_cycle=NULL,reminders=0",owner,payload,value);}catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}}
 public Object get(long owner){var rows=db.queryForList("SELECT * FROM customer_carts WHERE customer_id=?",owner);if(rows.isEmpty())return Map.of("items",List.of(),"status","EMPTY");var r=rows.getFirst();try{r.put("items",json.readTree(r.remove("items_json").toString()));return r;}catch(Exception e){throw new IllegalStateException(e);}}
 public void restore(long owner){db.update("UPDATE customer_carts SET status='RECOVERED',recovered_at=UTC_TIMESTAMP(6),updated_at=UTC_TIMESTAMP(6) WHERE customer_id=? AND status='ABANDONED'",owner);}
 public Object admin(){return Map.of("carts",db.queryForList("SELECT * FROM customer_carts WHERE value>0 ORDER BY updated_at DESC LIMIT 100"),"metrics",db.queryForMap("SELECT COUNT(*) carts,COALESCE(SUM(CASE WHEN status='ABANDONED' THEN value ELSE 0 END),0) potentialValue,COALESCE(SUM(CASE WHEN converted_order_id IS NOT NULL AND recovered_at IS NOT NULL THEN value ELSE 0 END),0) recoveredRevenue FROM customer_carts"));}
 @Scheduled(fixedDelayString="${CART_POLL_MS:60000}") @Transactional public void detect(){
  var carts=db.queryForList("SELECT customer_id FROM customer_carts WHERE status IN ('ACTIVE','RECOVERED') AND value>0 AND converted_order_id IS NULL AND updated_at<DATE_SUB(UTC_TIMESTAMP(6),INTERVAL ? MINUTE) FOR UPDATE",minutes);
  for(var cart:carts){long customer=((Number)cart.get("customer_id")).longValue();String cycle=UUID.randomUUID().toString();db.update("UPDATE customer_carts SET status='ABANDONED',reminder_cycle=?,reminders=1 WHERE customer_id=?",cycle,customer);mail.customer("cart-reminder:"+cycle,customer,"CART_ABANDONED","You left items in your NOVARA shopping bag. Your saved bag is ready whenever you are.","/account/saved-cart");}
 }
 public void converted(long owner,long order){db.update("UPDATE customer_carts SET status='CONVERTED',converted_order_id=? WHERE customer_id=?",order,owner);}
}
