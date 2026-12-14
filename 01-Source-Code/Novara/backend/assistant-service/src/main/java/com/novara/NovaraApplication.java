package com.novara;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@SpringBootApplication(
  exclude = org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class
)
@org.springframework.cloud.openfeign.EnableFeignClients
@EnableDiscoveryClient
@EnableMethodSecurity
public class NovaraApplication {

  public static void main(String[] args) {
    SpringApplication.run(NovaraApplication.class, args);
  }
}
