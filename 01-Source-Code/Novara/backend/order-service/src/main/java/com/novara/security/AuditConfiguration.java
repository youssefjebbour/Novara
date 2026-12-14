package com.novara.security;
import com.novara.security.AuthService.Identity;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.security.core.context.SecurityContextHolder;
@Configuration
public class AuditConfiguration implements WebMvcConfigurer {
 private final org.springframework.jdbc.core.JdbcTemplate recorder;
 public AuditConfiguration(org.springframework.jdbc.core.JdbcTemplate recorder){this.recorder=recorder;}
 @Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(new HandlerInterceptor(){
  @Override public void afterCompletion(HttpServletRequest req,HttpServletResponse res,Object handler,Exception ex){
   if(!req.getRequestURI().startsWith("/api/admin/")||Set.of("GET","HEAD","OPTIONS").contains(req.getMethod()))return;
   var auth=SecurityContextHolder.getContext().getAuthentication();
   if(auth==null||!(auth.getPrincipal() instanceof Identity id))return;
   try{recorder.update("INSERT INTO audit_logs(actor_id,actor_role,action,entity_path,result_status,correlation_id) VALUES(?,?,?,?,?,?)",id.userId(),id.role().name(),req.getMethod(),req.getRequestURI(),res.getStatus(),org.slf4j.MDC.get("correlationId"));}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(AuditConfiguration.class).warn("AUDIT_WRITE_FAILED {}",req.getRequestURI());}
  }
 });}
}
