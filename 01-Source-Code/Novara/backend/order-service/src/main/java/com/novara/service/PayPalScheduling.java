package com.novara.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class PayPalScheduling {
  @Bean("taskScheduler")
  public ThreadPoolTaskScheduler existingTaskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("commerce-recovery-");
    scheduler.setDaemon(true);
    return scheduler;
  }
  /** Provider latency must not block email, inventory or other existing recovery workers. */
  @Bean("paypalScheduler")
  public ThreadPoolTaskScheduler paypalScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("paypal-recovery-");
    scheduler.setDaemon(true);
    return scheduler;
  }
}
