package com.novara.api;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
@RestController public class AuditController{
 private final JdbcTemplate db;public AuditController(JdbcTemplate db){this.db=db;}
 public record Entry(Long actorId,String role,String action,String path,int status,String correlation){}
 @PostMapping("/internal/audit") public void record(@RequestBody Entry e){if(e.path()==null||e.path().length()>255||e.action()==null||e.action().length()>12)throw ApiException.bad("Invalid audit entry");db.update("INSERT INTO audit_logs(actor_id,actor_role,action,entity_path,result_status,correlation_id) VALUES(?,?,?,?,?,?)",e.actorId(),e.role(),e.action(),e.path(),e.status(),e.correlation());}
 @GetMapping("/api/admin/audit") @PreAuthorize("hasRole('ADMIN')") public Object list(@RequestParam(defaultValue="") String q){return db.queryForList("SELECT * FROM audit_logs WHERE entity_path LIKE ? ORDER BY id DESC LIMIT 200","%"+q+"%");}
}
