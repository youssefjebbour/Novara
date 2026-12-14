package com.novara.gateway;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class GatewayApplication {

  public static void main(String[] args) {
    SpringApplication.run(GatewayApplication.class, args);
  }

  @Bean
  RouteLocator routes(RouteLocatorBuilder b) {
    return b
      .routes()
      .route("assistant", r -> r.path("/api/admin/assistant/**","/api/ai/**").uri("lb://novara-assistant"))
      .route("analytics", r ->
        r.path("/api/admin/analytics/**", "/api/products/best-sellers").uri("lb://novara-analytics")
      )
      .route("order-aggregates", r ->
        r.path("/api/me/addresses", "/api/admin/customers/*", "/api/demo/catalog").uri("lb://novara-order")
      )
      .route("user", r ->
        r
          .path(
            "/api/auth/**",
            "/api/me",
            "/api/me/sessions/**",
            "/api/admin/users/**",
            "/api/admin/customers",
            "/api/newsletter"
          )
          .uri("lb://novara-user")
      )
      .route("product", r ->
        r
          .path(
            "/api/products/**",
            "/api/categories/**",
            "/api/admin/products/**",
            "/api/admin/categories/**",
            "/api/admin/inventory/**",
            "/api/admin/replenishment/**",
            "/api/admin/uploads",
            "/media/**",
            "/api/demo/config"
          )
          .uri("lb://novara-product")
      )
      .route("order", r ->
        r
          .path("/api/orders/**", "/api/returns/**", "/api/receipts", "/api/notification-preferences", "/api/admin/notifications/**", "/api/admin/returns/**", "/api/admin/orders/**", "/api/admin/payments/**", "/api/admin/shipments/**")
          .uri("lb://novara-order")
      )
      .route("promotions",r->r.path("/api/promotions","/api/admin/promotions/**").uri("lb://novara-order"))
      .route("commerce",r->r.path("/api/support/**","/api/admin/support/**","/api/loyalty/**","/api/admin/loyalty/**","/api/cart/**","/api/admin/cart-recovery/**").uri("lb://novara-order"))
      .route("audit",r->r.path("/api/admin/audit").uri("lb://novara-order"))
      .route("tracking",r->r.path("/api/tracking/**").uri("lb://novara-order"))
      .build();
  }
}
