package com.novara.service;

import com.novara.api.ApiException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Session-scoped locks fence stale lease holders across Order instances. */
@Component
public class OperationLocks {

  private final HikariDataSource pool;

  public OperationLocks(
    @Value("${spring.datasource.url}") String url,
    @Value("${spring.datasource.username}") String user,
    @Value("${spring.datasource.password}") String password
  ) {
    HikariConfig config = new HikariConfig();
    config.setJdbcUrl(url);
    config.setUsername(user);
    config.setPassword(password);
    config.setMaximumPoolSize(8);
    config.setMinimumIdle(0);
    config.setConnectionTimeout(2000);
    config.setPoolName("operation-locks");
    pool = new HikariDataSource(config);
  }

  public Guard acquire(String key) {
    Connection connection = null;
    try {
      connection = pool.getConnection();
      try (var statement = connection.prepareStatement("SELECT GET_LOCK(?,0)")) {
        statement.setString(1, key);
        try (var result = statement.executeQuery()) {
          if (!result.next() || result.getInt(1) != 1) {
            connection.close();
            throw ApiException.conflict("Operation is already running. Retry the same request.");
          }
        }
      }
      return new Guard(connection, key);
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      if (connection != null) try {
        connection.close();
      } catch (Exception ignored) {}
      throw new ApiException(
        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
        "Operation coordination is temporarily unavailable"
      );
    }
  }

  @PreDestroy
  public void close() {
    pool.close();
  }

  public record Guard(Connection connection, String key) implements AutoCloseable {
    public void close() {
      try (connection; var statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
        statement.setString(1, key);
        statement.execute();
      } catch (Exception ignored) {
        /* A lost connection releases its named lock on MySQL. */
      }
    }
  }
}
