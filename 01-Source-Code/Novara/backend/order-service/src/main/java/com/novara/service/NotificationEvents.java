package com.novara.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Writes only to the local outbox, in the business operation's transaction. */
@Service
public class NotificationEvents {
  private final JdbcTemplate db;
  public NotificationEvents(JdbcTemplate db) { this.db = db; }

  public void customer(String key, long customer, String type, String note, String path) {
    db.update("INSERT INTO notifications(event_key,customer_id,type,note,target_path) VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE event_key=VALUES(event_key)",
        key, customer, type, note, path);
  }

  public void shipment(long shipment, String type, String note) {
    long event = db.queryForObject("SELECT MAX(id) FROM shipment_events WHERE shipment_id=?", Long.class, shipment);
    db.update("INSERT INTO notifications(event_key,order_id,customer_id,recipient,type,note) SELECT ?,o.id,o.customer_id,o.customer_email,?,? FROM shipments s JOIN orders o ON o.id=s.order_id WHERE s.id=?",
        "shipment-event:" + event, "SHIPMENT_" + type, note, shipment);
  }
}
