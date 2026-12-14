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
 private final com.novara.remote.AuditClient recorder;
 public AuditConfiguration(@org.springframework.context.annotation.Lazy com.novara.remote.AuditClient recorder){this.recorder=recorder;}
 @Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(new HandlerInterceptor(){
  @Override public void afterCompletion(HttpServletRequest req,HttpServletResponse res,Object handler,Exception ex){
   if(!req.getRequestURI().startsWith("/api/admin/")||Set.of("GET","HEAD","OPTIONS").contains(req.getMethod()))return;
   var auth=SecurityContextHolder.getContext().getAuthentication();
   if(auth==null||!(auth.getPrincipal() instanceof Identity id))return;
   try{recorder.record(Map.of("actorId",id.userId(),"role",id.role().name(),"action",req.getMethod(),"path",req.getRequestURI(),"status",res.getStatus(),"correlation",Objects.toString(org.slf4j.MDC.get("correlationId"),"")));}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(AuditConfiguration.class).warn("AUDIT_WRITE_FAILED {}",req.getRequestURI());}
  }
 });}
}
