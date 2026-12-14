package com.novara.service;
import com.novara.api.ApiException;
import com.novara.domain.Repositories.Products;
import com.novara.domain.Model.User;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service public class ReplenishmentService{
 private final JdbcTemplate db;private final Products products;private final CatalogService catalog;
 public ReplenishmentService(JdbcTemplate db,Products products,CatalogService catalog){this.db=db;this.products=products;this.catalog=catalog;}
 public Object overview(){return Map.of("suppliers",db.queryForList("SELECT * FROM suppliers ORDER BY name"),"orders",db.queryForList("SELECT po.*,p.name product_name,p.sku,s.name supplier_name FROM purchase_orders po JOIN products p ON p.id=po.product_id JOIN suppliers s ON s.id=po.supplier_id ORDER BY po.id DESC LIMIT 100"),"lowStock",db.queryForList("SELECT p.id,p.name,p.sku,i.quantity,i.low_stock_threshold,GREATEST(i.low_stock_threshold*3-i.quantity,1) suggestedQuantity FROM products p JOIN inventory i ON i.product_id=p.id WHERE p.active=1 AND i.quantity<=i.low_stock_threshold ORDER BY i.quantity"));}
 public void supplier(String name,String email,int lead){db.update("INSERT INTO suppliers(name,email,lead_days) VALUES(?,?,?)",name,email,lead);}
 public void create(long supplier,long product,int quantity){if(db.queryForObject("SELECT COUNT(*) FROM suppliers WHERE id=?",Long.class,supplier)==0)throw ApiException.missing("Supplier");if(!products.existsById(product))throw ApiException.missing("Product");db.update("INSERT INTO purchase_orders(supplier_id,product_id,quantity) VALUES(?,?,?)",supplier,product,quantity);}
 @Transactional public void transition(long id,String target){var rows=db.queryForList("SELECT * FROM purchase_orders WHERE id=? FOR UPDATE",id);if(rows.isEmpty())throw ApiException.missing("Purchase order");String status=rows.getFirst().get("status").toString();boolean valid=switch(status){case "DRAFT"->Set.of("SUBMITTED","CANCELLED").contains(target);case "SUBMITTED"->Set.of("APPROVED","CANCELLED").contains(target);case "APPROVED"->Set.of("ORDERED","CANCELLED").contains(target);default->false;};if(!valid)throw ApiException.conflict("Invalid purchase order transition");db.update("UPDATE purchase_orders SET status=? WHERE id=?",target,id);}
 @Transactional public void receive(long id,int quantity,long actor){var rows=db.queryForList("SELECT * FROM purchase_orders WHERE id=? FOR UPDATE",id);if(rows.isEmpty())throw ApiException.missing("Purchase order");var po=rows.getFirst();if(!Set.of("ORDERED","PARTIALLY_RECEIVED").contains(po.get("status")))throw ApiException.conflict("Purchase order is not awaiting goods");int received=((Number)po.get("received")).intValue()+quantity,total=((Number)po.get("quantity")).intValue();if(quantity<1||received>total)throw ApiException.bad("Received quantity exceeds outstanding units");var product=products.lock(((Number)po.get("product_id")).longValue()).orElseThrow();var user=new User();user.id=actor;user.name="Purchase receiving staff";catalog.move(product,quantity,"Purchase order #"+id,user,null);db.update("UPDATE purchase_orders SET received=?,status=? WHERE id=?",received,received==total?"RECEIVED":"PARTIALLY_RECEIVED",id);}
 public void threshold(long product,int threshold){if(db.update("UPDATE inventory SET low_stock_threshold=? WHERE product_id=?",threshold,product)==0)throw ApiException.missing("Product");}
}
