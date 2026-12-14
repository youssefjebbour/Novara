package com.novara.service;
import com.novara.api.ApiException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportService{
 private final JdbcTemplate db;private final NotificationEvents mail;public SupportService(JdbcTemplate db,NotificationEvents mail){this.db=db;this.mail=mail;}
 public List<Map<String,Object>> list(Long customer){return customer==null?db.queryForList("SELECT * FROM support_tickets ORDER BY updated_at DESC LIMIT 100"):db.queryForList("SELECT * FROM support_tickets WHERE customer_id=? ORDER BY updated_at DESC LIMIT 100",customer);}
 private Map<String,Object> owned(long id,Long customer){var rows=customer==null?db.queryForList("SELECT * FROM support_tickets WHERE id=?",id):db.queryForList("SELECT * FROM support_tickets WHERE id=? AND customer_id=?",id,customer);if(rows.isEmpty())throw ApiException.missing("Support ticket");return rows.getFirst();}
 public Map<String,Object> detail(long id,Long customer){var ticket=owned(id,customer);ticket.put("messages",db.queryForList("SELECT * FROM support_messages WHERE ticket_id=?"+(customer==null?"":" AND internal_note=0")+" ORDER BY id",id));return ticket;}
 @Transactional public long create(long customer,String subject,String category,Long order,String body){
  if(order!=null&&db.queryForObject("SELECT COUNT(*) FROM orders WHERE id=? AND customer_id=?",Long.class,order,customer)==0)throw ApiException.missing("Order");
  db.update("INSERT INTO support_tickets(customer_id,order_id,subject,category) VALUES(?,?,?,?)",customer,order,subject,category);long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);reply(id,customer,false,false,body);mail.customer("ticket-created:"+id,customer,"TICKET_CREATED","We received your support request #"+id+": "+subject,"/account/support");return id;
 }
 @Transactional public void reply(long id,long actor,boolean staff,boolean internal,String body){var ticket=owned(id,staff?null:actor);if("CLOSED".equals(ticket.get("status")))throw ApiException.conflict("Closed tickets cannot receive replies");if(internal&&!staff)throw ApiException.denied();db.update("INSERT INTO support_messages(ticket_id,actor_id,staff,internal_note,body) VALUES(?,?,?,?,?)",id,actor,staff,internal,body);long messageId=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);if(staff&&!internal)mail.customer("ticket-reply:"+messageId,((Number)ticket.get("customer_id")).longValue(),"TICKET_REPLY","Support replied to ticket #"+id+": "+ticket.get("subject"),"/account/support");db.update("UPDATE support_tickets SET updated_at=UTC_TIMESTAMP(6),status=? WHERE id=?",staff?"WAITING_FOR_CUSTOMER":"OPEN",id);}
 @Transactional public void update(long id,String status,String priority,Long assigned){var ticket=owned(id,null);if(!Set.of("OPEN","ASSIGNED","IN_PROGRESS","WAITING_FOR_CUSTOMER","RESOLVED","CLOSED").contains(status)||!Set.of("LOW","NORMAL","HIGH","URGENT").contains(priority))throw ApiException.bad("Invalid ticket status or priority");db.update("UPDATE support_tickets SET status=?,priority=?,assigned_to=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?",status,priority,assigned,id);if(!status.equals(ticket.get("status")))mail.customer("ticket-status:"+id+":"+UUID.randomUUID(),((Number)ticket.get("customer_id")).longValue(),"TICKET_"+status,"Your support ticket #"+id+" is now "+status.toLowerCase(Locale.ROOT).replace('_',' '),"/account/support");}
}
