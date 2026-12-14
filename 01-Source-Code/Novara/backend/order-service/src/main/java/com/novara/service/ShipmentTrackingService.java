package com.novara.service;
import com.novara.api.ApiException;
import com.novara.api.Requests;
import com.novara.domain.Model.OrderStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Service public class ShipmentTrackingService{
 private final JdbcTemplate db;private final OrderService orders;private final NotificationEvents mail;
 public ShipmentTrackingService(JdbcTemplate db,OrderService orders,NotificationEvents mail){this.db=db;this.orders=orders;this.mail=mail;}
 public Object mine(long customer){return db.queryForList("SELECT s.*,o.number order_number FROM shipments s JOIN orders o ON o.id=s.order_id WHERE o.customer_id=? ORDER BY s.id DESC",customer);}
 public Object timeline(long id,Long customer){var rows=customer==null?db.queryForList("SELECT s.* FROM shipments s WHERE s.id=?",id):db.queryForList("SELECT s.* FROM shipments s JOIN orders o ON o.id=s.order_id WHERE s.id=? AND o.customer_id=?",id,customer);if(rows.isEmpty())throw ApiException.missing("Shipment");return Map.of("shipment",rows.getFirst(),"events",db.queryForList("SELECT status,note,created_at FROM shipment_events WHERE shipment_id=? ORDER BY id",id));}
 @Transactional public void progress(long id,String target,String note,long actor){var rows=db.queryForList("SELECT s.*,o.status order_status FROM shipments s JOIN orders o ON o.id=s.order_id WHERE s.id=? FOR UPDATE",id);if(rows.isEmpty())throw ApiException.missing("Shipment");var s=rows.getFirst();String status=s.get("status").toString();Set<String> next=switch(status){case "CREATED","LABEL_CREATED"->Set.of("PICKED_UP","IN_TRANSIT","CANCELLED");case "PICKED_UP"->Set.of("IN_TRANSIT","DELIVERY_FAILED");case "IN_TRANSIT"->Set.of("OUT_FOR_DELIVERY","DELIVERY_FAILED","DELIVERED");case "OUT_FOR_DELIVERY"->Set.of("DELIVERED","DELIVERY_FAILED");case "DELIVERY_FAILED"->Set.of("IN_TRANSIT","OUT_FOR_DELIVERY","RETURN_TO_SENDER");default->Set.of();};if(!next.contains(target))throw ApiException.conflict("Invalid shipment transition");long order=((Number)s.get("order_id")).longValue();if(target.equals("IN_TRANSIT")&&s.get("order_status").equals("PROCESSING"))orders.transition(order,new Requests.Transition(OrderStatus.SHIPPED,note),actor);if(target.equals("DELIVERED"))orders.transition(order,new Requests.Transition(OrderStatus.DELIVERED,note),actor);db.update("UPDATE shipments SET status=? WHERE id=?",target,id);db.update("INSERT INTO shipment_events(shipment_id,status,note,actor_id) VALUES(?,?,?,?)",id,target,note,actor);if(!Set.of("IN_TRANSIT","DELIVERED").contains(target))mail.shipment(id,target,note);}
}
