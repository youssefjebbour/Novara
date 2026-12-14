package com.novara.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.ApiException;
import com.novara.common.InternalContracts.*;
import com.novara.domain.Model.*;
import com.novara.domain.Repositories.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

  private final JdbcTemplate db;
  private final Products products;
  private final Inventories stocks;
  private final CatalogService catalog;
  private final ObjectMapper json;

  public ReservationService(JdbcTemplate d, Products p, Inventories i, CatalogService c, ObjectMapper j) {
    db = d;
    products = p;
    stocks = i;
    catalog = c;
    json = j;
  }

  private List<Quote> decode(String s) {
    try {
      return json.readValue(s, new TypeReference<List<Quote>>() {});
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @Transactional
  public void receive(String id, StockReceipt receipt) {
    if(!id.matches("[A-Za-z0-9-]{1,100}"))throw ApiException.bad("Invalid stock receipt ID");
    String hash=com.novara.security.AuthService.hash(encode(receipt));
    int inserted=db.update("INSERT IGNORE INTO stock_receipts(id,request_hash) VALUES(?,?)",id,hash);
    String recorded=db.queryForObject("SELECT request_hash FROM stock_receipts WHERE id=? FOR UPDATE",String.class,id);
    if(!hash.equals(recorded))throw ApiException.conflict("Stock receipt ID reused with different items");
    if(inserted==0)return;
    var actor=new User();actor.id=receipt.actorId();actor.name=receipt.actorName();
    var quantities=new TreeMap<Long,Integer>();
    for(var item:receipt.items())quantities.merge(item.productId(),item.quantity(),Integer::sum);
    for(var item:quantities.entrySet()){
      if(item.getValue()<1||item.getValue()>99)throw ApiException.bad("Invalid received quantity");
      var product=products.lock(item.getKey()).orElseThrow(()->ApiException.missing("Product"));
      catalog.move(product,item.getValue(),"Accepted return "+id,actor,receipt.orderId());
    }
  }

  private String encode(Object x) {
    try {
      return json.writeValueAsString(x);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private Map<String, Object> locked(String id) {
    var rows = db.queryForList("SELECT * FROM reservations WHERE id=? FOR UPDATE", id);
    if (rows.isEmpty()) throw ApiException.missing("Reservation");
    return rows.getFirst();
  }

  private Reservation view(Map<String, Object> r) {
    return new Reservation(
      (String) r.get("id"),
      (String) r.get("state"),
      (String) r.get("request_hash"),
      decode((String) r.get("items_json"))
    );
  }

  @Transactional
  public Reservation reserve(String id, Reserve request) {
    if (!id.matches("[a-zA-Z0-9-]{1,80}")) throw ApiException.bad("Invalid reservation ID");
    db.update(
      "INSERT INTO reservations(id,request_hash,state,items_json,actor_id,actor_name,created_at,updated_at) VALUES (?,?,'NEW','[]',?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id",
      id,
      request.requestHash(),
      request.actorId(),
      request.actorName()
    );
    var row = locked(id);
    if (!row.get("request_hash").equals(request.requestHash())) throw ApiException.conflict(
      "Reservation key reused with a different request"
    );
    if (!row.get("state").equals("NEW")) {
      if (row.get("state").equals("RELEASED")) throw ApiException.conflict("Reservation already released");
      return view(row);
    }
    TreeMap<Long, Integer> quantities = new TreeMap<>();
    for (var l : request.items()) quantities.merge(l.productId(), l.quantity(), Integer::sum);
    List<Quote> quotes = new ArrayList<>();
    User actor = new User();
    actor.id = request.actorId();
    actor.name = request.actorName();
    for (var line : quantities.entrySet()) {
      if (line.getValue() < 1 || line.getValue() > 99) throw ApiException.bad(
        "Maximum quantity per product is 99"
      );
      var p = products.lock(line.getKey()).orElseThrow(() -> ApiException.missing("Product"));
      if (!p.active) throw ApiException.conflict(p.name + " is no longer available");
      var stock = stocks.lockByProductId(p.id).orElseThrow();
      if (stock.quantity < line.getValue()) throw ApiException.conflict("Insufficient stock for " + p.name);
      catalog.move(p, -line.getValue(), "Reservation " + id, actor, null);
      quotes.add(
        new Quote(
          p.id,
          p.name,
          p.sku,
          p.images.isEmpty() ? "" : p.images.getFirst(),
          p.price,
          line.getValue()
        )
      );
      db.update("INSERT INTO reservation_items VALUES (?,?,?)", id, p.id, line.getValue());
    }
    db.update(
      "UPDATE reservations SET state='RESERVED',items_json=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?",
      encode(quotes),
      id
    );
    return new Reservation(id, "RESERVED", request.requestHash(), quotes);
  }

  @Transactional
  public Reservation get(String id) {
    return view(locked(id));
  }

  @Transactional
  public Reservation finalizeReservation(String id) {
    var r = locked(id);
    if (r.get("state").equals("RELEASED")) throw ApiException.conflict(
      "Cannot finalize a released reservation"
    );
    db.update("UPDATE reservations SET state='FINALIZED',updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
    return view(locked(id));
  }

  @Transactional
  public Reservation release(String id) {
    // Tombstone prevents an in-flight or delayed reserve from allocating after compensation.
    db.update(
      "INSERT INTO reservations(id,request_hash,state,items_json,created_at,updated_at) VALUES (?,'','RELEASED','[]',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id",
      id
    );
    var r = locked(id);
    if (r.get("state").equals("RELEASED")) return view(r);
    User actor = new User();
    actor.id = (Long) r.get("actor_id");
    actor.name = (String) r.get("actor_name");
    for (var q : decode((String) r.get("items_json")))
      catalog.move(products.lock(q.productId()).orElseThrow(), q.quantity(), "Release " + id, actor, null);
    db.update("UPDATE reservations SET state='RELEASED',updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
    return view(locked(id));
  }
}
