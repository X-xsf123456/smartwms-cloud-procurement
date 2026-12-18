package com.smartwms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

@Component
@RequiredArgsConstructor
public class Cache {

  private final StringRedisTemplate redis;
  private final ObjectMapper json;

  @Value("${wms.prefix}")
  private String prefix;

  public String read(String key) {
    return redis.opsForValue().get(prefix + key);
  }

  public void save(String key, String value, long seconds) {
    redis.opsForValue().set(prefix + key, value, Duration.ofSeconds(seconds));
  }

  public void forget(String key) {
    redis.delete(prefix + key);
  }

  public boolean claim(String key) {
    return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(prefix + key, "1", Duration.ofMinutes(5)));
  }

  public void invalidate(String group) {
    Runnable bump = () -> redis.opsForValue().increment(prefix + "epoch:" + group);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) bump.run();
    else TransactionSynchronizationManager.registerSynchronization(
      new TransactionSynchronization() {
        public void afterCommit() {
          bump.run();
        }
      }
    );
  }

  public <T> T cached(String group, String key, Class<T> type, int seconds, Supplier<T> load) {
    var name = group + ":" + read("epoch:" + group) + ":" + key;
    String hit = read(name);
    try {
      if (hit != null) return json.readValue(hit, type);
      T value = load.get();
      save(name, json.writeValueAsString(value), seconds);
      return value;
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
