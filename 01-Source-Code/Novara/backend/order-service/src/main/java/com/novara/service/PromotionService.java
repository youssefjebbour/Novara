package com.novara.service;

import com.novara.api.ApiException;
import com.novara.domain.Model.Order;
import com.novara.remote.ProductClient;
import java.math.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PromotionService {
  private final JdbcTemplate db;private final ProductClient products;
  public PromotionService(JdbcTemplate db,ProductClient products){this.db=db;this.products=products;}
  public record Campaign(String code,String name,String kind,BigDecimal value,BigDecimal minimumCart,BigDecimal maximumDiscount,Instant startsAt,Instant expiresAt,int globalLimit,int customerLimit,Long productId,Long categoryId,Long customerId,boolean firstOrderOnly,boolean active){}
  @Transactional public void save(Campaign c){
    if(c.code()==null||!c.code().matches("[A-Za-z0-9_-]{3,40}")||c.name()==null||c.name().isBlank()||c.name().length()>120)throw ApiException.bad("Enter a valid code and campaign name");
    if(!Set.of("PERCENT","FIXED").contains(c.kind())||c.value()==null||c.value().signum()<=0||c.value().scale()>2||c.value().compareTo(new BigDecimal("999999.99"))>0)throw ApiException.bad("Invalid discount");
    if(c.kind().equals("PERCENT")&&c.value().compareTo(new BigDecimal("100"))>0)throw ApiException.bad("Percentage cannot exceed 100");
    if(c.minimumCart()==null||c.minimumCart().signum()<0||c.maximumDiscount()!=null&&c.maximumDiscount().signum()<=0||c.globalLimit()<1||c.customerLimit()<1||c.startsAt()==null||c.expiresAt()==null||!c.expiresAt().isAfter(c.startsAt()))throw ApiException.bad("Invalid campaign limits or dates");
    if(c.productId()!=null&&products.batch(List.of(c.productId())).isEmpty())throw ApiException.bad("Product does not exist");
    db.update("INSERT INTO promotions(code,name,kind,value,minimum_cart,maximum_discount,starts_at,expires_at,global_limit,customer_limit,product_id,category_id,customer_id,first_order_only,active) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",c.code().toUpperCase(Locale.ROOT),c.name(),c.kind(),c.value(),c.minimumCart(),c.maximumDiscount(),Timestamp.from(c.startsAt()),Timestamp.from(c.expiresAt()),c.globalLimit(),c.customerLimit(),c.productId(),c.categoryId(),c.customerId(),c.firstOrderOnly(),c.active());
  }
  public List<Map<String,Object>> list(Long customer){return customer==null?db.queryForList("SELECT p.*,(SELECT COUNT(*) FROM promotion_redemptions r WHERE r.promotion_id=p.id) redemptions FROM promotions p ORDER BY id DESC LIMIT 100"):db.queryForList("SELECT id,code,name,kind,value,minimum_cart,maximum_discount,starts_at,expires_at,product_id,category_id,first_order_only FROM promotions WHERE active=1 AND starts_at<=UTC_TIMESTAMP(6) AND expires_at>UTC_TIMESTAMP(6) AND (customer_id IS NULL OR customer_id=?) ORDER BY expires_at",customer);}
  @Transactional public void active(long id,boolean active){if(db.update("UPDATE promotions SET active=? WHERE id=?",active,id)==0)throw ApiException.missing("Promotion");}
  public void apply(Order order,String code){
    if(code==null||code.isBlank())return;
    var rows=db.queryForList("SELECT * FROM promotions WHERE code=? FOR UPDATE",code.trim().toUpperCase(Locale.ROOT));
    if(rows.isEmpty())throw ApiException.bad("Coupon not found");var p=rows.getFirst();
    if(!truth(p.get("active"))||Instant.now().isBefore(instant(p.get("starts_at")))||!Instant.now().isBefore(instant(p.get("expires_at"))))throw ApiException.conflict("Coupon is inactive or outside its validity dates");
    if(p.get("customer_id")!=null&&((Number)p.get("customer_id")).longValue()!=order.customer.id)throw ApiException.conflict("Coupon is assigned to another customer");
    if(order.subtotal.compareTo((BigDecimal)p.get("minimum_cart"))<0)throw ApiException.conflict("Cart does not meet the coupon minimum");
    if(db.queryForObject("SELECT COUNT(*) FROM promotion_redemptions WHERE promotion_id=?",Long.class,p.get("id"))>=((Number)p.get("global_limit")).longValue())throw ApiException.conflict("Coupon usage limit reached");
    if(db.queryForObject("SELECT COUNT(*) FROM promotion_redemptions WHERE promotion_id=? AND customer_id=?",Long.class,p.get("id"),order.customer.id)>=((Number)p.get("customer_limit")).longValue())throw ApiException.conflict("Customer coupon usage limit reached");
    if(truth(p.get("first_order_only"))&&db.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id=? AND status<>'CANCELLED'",Long.class,order.customer.id)>0)throw ApiException.conflict("Coupon is for first orders only");
    var metadata=new HashMap<Long,Map<String,Object>>();if(p.get("category_id")!=null)for(var product:products.batch(order.items.stream().map(i->i.productId).toList()))metadata.put(((Number)product.get("id")).longValue(),product);
    var eligible=order.items.stream().filter(i->p.get("product_id")==null||((Number)p.get("product_id")).longValue()==i.productId).filter(i->{if(p.get("category_id")==null)return true;var product=metadata.get(i.productId);return product!=null&&((Number)((Map<?,?>)product.get("category")).get("id")).longValue()==((Number)p.get("category_id")).longValue();}).toList();
    BigDecimal base=eligible.stream().map(i->i.unitPrice.multiply(BigDecimal.valueOf(i.quantity))).reduce(BigDecimal.ZERO,BigDecimal::add);
    if(base.signum()==0)throw ApiException.conflict("No products in this cart qualify for the coupon");
    BigDecimal discount=p.get("kind").equals("PERCENT")?base.multiply((BigDecimal)p.get("value")).divide(new BigDecimal("100"),2,RoundingMode.HALF_UP):(BigDecimal)p.get("value");
    if(p.get("maximum_discount")!=null)discount=discount.min((BigDecimal)p.get("maximum_discount"));discount=discount.min(base);BigDecimal remaining=discount;
    for(int n=0;n<eligible.size();n++){var item=eligible.get(n);BigDecimal line=item.unitPrice.multiply(BigDecimal.valueOf(item.quantity));item.discount=n==eligible.size()-1?remaining:discount.multiply(line).divide(base,2,RoundingMode.DOWN);remaining=remaining.subtract(item.discount);}
    order.discount=discount;order.couponCode=p.get("code").toString();order.total=order.total.subtract(discount);
  }
  public void redeem(Order order){if(order.couponCode!=null)db.update("INSERT INTO promotion_redemptions(promotion_id,order_id,customer_id,discount) SELECT id,?,?,? FROM promotions WHERE code=?",order.id,order.customer.id,order.discount,order.couponCode);}
  private static Instant instant(Object value){return value instanceof Timestamp t?t.toInstant():((java.time.LocalDateTime)value).toInstant(java.time.ZoneOffset.UTC);}
  private static boolean truth(Object o){return Boolean.TRUE.equals(o)||(o instanceof Number n&&n.intValue()!=0);}
}
