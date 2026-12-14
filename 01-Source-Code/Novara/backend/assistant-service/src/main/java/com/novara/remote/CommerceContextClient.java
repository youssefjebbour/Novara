package com.novara.remote;
import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
@FeignClient(name="novara-order",contextId="commerce-context")
public interface CommerceContextClient{
 @GetMapping("/internal/orders/ai/customer/{id}") Map<String,Object> customer(@PathVariable("id") long id);
 @GetMapping("/internal/orders/ai/demand/{id}") Map<String,Object> demand(@PathVariable("id") long id);
}
