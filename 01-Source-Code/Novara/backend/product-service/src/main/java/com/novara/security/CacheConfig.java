package com.novara.security;

import java.time.Duration;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.cache.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.*;

@Configuration
@EnableCaching
public class CacheConfig {

  @Bean
  RedisCacheManager cacheManager(RedisConnectionFactory cf) {
    return RedisCacheManager.builder(cf)
      .cacheDefaults(
        RedisCacheConfiguration.defaultCacheConfig()
          .entryTtl(Duration.ofMinutes(5))
          .disableCachingNullValues()
          .serializeValuesWith(
            RedisSerializationContext.SerializationPair.fromSerializer(
              new Jackson2JsonRedisSerializer<>(
                new com.fasterxml.jackson.databind.ObjectMapper(),
                com.fasterxml.jackson.databind.type.TypeFactory.defaultInstance().constructCollectionType(
                  java.util.ArrayList.class,
                  com.novara.api.Views.CategoryView.class
                )
              )
            )
          )
      )
      .transactionAware()
      .build();
  }
}
