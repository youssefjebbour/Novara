package com.novara.remote;
import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
@FeignClient(name="novara-order",contextId="audit")
public interface AuditClient{@PostMapping("/internal/audit") void record(@RequestBody Map<String,Object> entry);}
