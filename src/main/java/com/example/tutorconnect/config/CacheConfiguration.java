package com.example.tutorconnect.config;

import java.time.Duration;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/**
 * Caching for the public list of open sessions.
 *
 * <p>{@code app.cache.type} picks the store: {@code none} (default; every read goes to the
 * database), {@code memory} (one instance, for development and tests) or {@code redis} (shared,
 * with a TTL; connection from {@code REDIS_URL}). The database stays the only source of truth:
 * booking always re-checks the slot inside its transaction, so a cached list can at worst offer a
 * slot that was just taken, and the booking then answers 409.
 *
 * <p>The caching advice runs outside the transaction advice ({@code HIGHEST_PRECEDENCE}) and the
 * caches are transaction-aware, so an eviction always happens after the change it reflects has
 * committed.
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching(order = Ordered.HIGHEST_PRECEDENCE)
public class CacheConfiguration {
  public static final String AVAILABLE_SLOTS = "availableSlots";
  private static final Logger log = LoggerFactory.getLogger(CacheConfiguration.class);

  @Bean
  CacheManager cacheManager(
      @Value("${app.cache.type:none}") String type,
      @Value("${app.cache.availability-ttl:30s}") Duration ttl,
      @Value("${app.cache.retry-after:30s}") Duration retryAfter,
      ObjectProvider<RedisConnectionFactory> redis) {
    String kind = type.strip().toLowerCase(Locale.ROOT);
    log.info("cache_store type={} availabilityTtlSeconds={}", kind, ttl.toSeconds());
    return switch (kind) {
      case "none" -> new NoOpCacheManager();
      case "memory" -> new ResilientCacheManager(new ConcurrentMapCacheManager(AVAILABLE_SLOTS), retryAfter);
      case "redis" -> {
        var defaults =
            RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                .disableCachingNullValues()
                // Bump the version when cached types change shape, so old entries are never read.
                .prefixCacheNameWith("tutorconnect:v1:");
        // immediateWrites: with Lettuce, Spring Data Redis 4 otherwise sends puts and clears
        // asynchronously and returns before Redis has applied them, so a listing right after a
        // booking could still read the evicted entry. Clears use SCAN, which does not block Redis.
        var manager =
            RedisCacheManager.builder(
                    RedisCacheWriter.create(
                        redis.getObject(),
                        writer -> writer.batchStrategy(BatchStrategies.scan(500)).immediateWrites()))
                .cacheDefaults(defaults)
                .initialCacheNames(Set.of(AVAILABLE_SLOTS))
                .build();
        manager.afterPropertiesSet();
        yield new ResilientCacheManager(manager, retryAfter);
      }
      default ->
          throw new IllegalStateException(
              "app.cache.type must be none, memory or redis, not '" + type + "'.");
    };
  }

  /**
   * Seed scripts, demo-data loads or a deploy may have changed slots while this instance was down,
   * so start from an empty cache.
   */
  @EventListener(ApplicationReadyEvent.class)
  void clearOnStartup(ApplicationReadyEvent event) {
    var cache = event.getApplicationContext().getBean(CacheManager.class).getCache(AVAILABLE_SLOTS);
    if (cache != null) cache.clear();
  }

  /** Wraps every cache of a store in {@link ResilientCache} and defers writes to after commit. */
  static final class ResilientCacheManager implements CacheManager {
    private final CacheManager store;
    private final Duration retryAfter;
    private final Map<String, Cache> caches = new ConcurrentHashMap<>();

    ResilientCacheManager(CacheManager store, Duration retryAfter) {
      this.store = store;
      this.retryAfter = retryAfter;
    }

    @Override
    public Cache getCache(String name) {
      return caches.computeIfAbsent(
          name,
          n -> {
            var cache = store.getCache(n);
            return cache == null
                ? null
                : new TransactionAwareCacheDecorator(new ResilientCache(cache, retryAfter));
          });
    }

    @Override
    public Collection<String> getCacheNames() {
      return store.getCacheNames();
    }
  }
}
