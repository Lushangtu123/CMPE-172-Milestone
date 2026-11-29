package com.example.tutorconnect.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

class ResilientCacheTests {
  /** A store that can be switched off, like a Redis server going away. */
  static final class FlakyStore extends ConcurrentMapCache {
    final AtomicBoolean down = new AtomicBoolean();

    FlakyStore() {
      super("availableSlots");
    }

    void check() {
      if (down.get()) throw new IllegalStateException("store unavailable");
    }

    @Override
    public ValueWrapper get(Object key) {
      check();
      return super.get(key);
    }

    @Override
    public void put(Object key, Object value) {
      check();
      super.put(key, value);
    }

    @Override
    public void evict(Object key) {
      check();
      super.evict(key);
    }

    @Override
    public void clear() {
      check();
      super.clear();
    }

    @Override
    public boolean evictIfPresent(Object key) {
      check();
      return super.evictIfPresent(key);
    }

    @Override
    public boolean invalidate() {
      check();
      return super.invalidate();
    }
  }

  @Test
  void aLoadThatOverlapsAnEvictionDoesNotStoreItsStaleResult() {
    var store = new ConcurrentMapCache("availableSlots");
    var cache = new ResilientCache(store, Duration.ofSeconds(30));
    // The listing query is running when a booking commits and evicts the cache.
    Callable<String> loader =
        () -> {
          cache.clear();
          return "slot 1 still open";
        };
    assertThat(cache.get("all", loader)).isEqualTo("slot 1 still open");
    assertThat(store.get("all")).as("stale result was not cached").isNull();
    // With nothing overlapping, the next load is cached as usual.
    assertThat(cache.get("all", () -> "fresh")).isEqualTo("fresh");
    assertThat(store.get("all").get()).isEqualTo("fresh");
  }

  @Test
  void anOutageFallsBackToTheLoaderAndIsSkippedUntilRetry() {
    var store = new FlakyStore();
    var cache = new ResilientCache(store, Duration.ofMinutes(1));
    store.down.set(true);
    var loads = new AtomicInteger();
    assertThat(cache.get("all", () -> "from database " + loads.incrementAndGet()))
        .isEqualTo("from database 1");
    assertThat(cache.degraded()).isTrue();
    // While degraded the store is not touched at all, so a dead Redis costs no extra timeouts.
    store.down.set(false);
    assertThat(cache.get("all", () -> "from database " + loads.incrementAndGet()))
        .isEqualTo("from database 2");
    assertThat(store.get("all")).isNull();
  }

  @Test
  void evictionsMissedDuringAnOutageClearTheStoreBeforeItIsUsedAgain() throws Exception {
    var store = new FlakyStore();
    var cache = new ResilientCache(store, Duration.ofMillis(20));
    cache.get("all", () -> "slot 1 open");
    store.down.set(true);
    cache.clear(); // a booking committed while the store was unreachable
    assertThat(cache.degraded()).isTrue();
    store.down.set(false);
    Thread.sleep(40);
    assertThat(cache.get("all", () -> "slot 1 taken"))
        .as("the pre-outage entry is not served after recovery")
        .isEqualTo("slot 1 taken");
    assertThat(cache.degraded()).isFalse();
  }

  @Test
  void loaderErrorsReachTheCallerAndAreNotTreatedAsAnOutage() {
    var cache = new ResilientCache(new ConcurrentMapCache("availableSlots"), Duration.ofSeconds(30));
    var failure = new IllegalArgumentException("invalid filter");
    try {
      cache.get(
          "all",
          () -> {
            throw failure;
          });
    } catch (Cache.ValueRetrievalException e) {
      assertThat(e.getCause()).isSameAs(failure);
    }
    assertThat(cache.degraded()).isFalse();
  }
}
