package com.example.tutorconnect.config;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;

/**
 * Wraps a cache (Redis or in-memory) so that it can only ever make reads faster, never wrong or
 * unavailable.
 *
 * <ul>
 *   <li><b>Degrades instead of failing.</b> If the store throws (Redis down, timeout), the cache is
 *       skipped for {@code retryAfter} and requests go straight to the database. Evictions that
 *       could not reach the store are remembered, and the whole cache is cleared before it is used
 *       again, so nothing written before the outage can be served after it.
 *   <li><b>One load per key at a time.</b> Concurrent misses for the same key wait for a single
 *       database query (striped locks, so the lock table never grows).
 *   <li><b>No stale write-back.</b> A load that started before an eviction must not put its
 *       now-outdated result into the cache after that eviction. Every eviction bumps a generation
 *       under a write lock; a load only stores its result, under the read lock, if the generation
 *       is unchanged. Within one application instance this closes the classic cache-aside race
 *       between a reader and a booking. Across instances that share Redis, the entry TTL bounds it.
 * </ul>
 */
final class ResilientCache implements Cache {
  private static final Logger log = LoggerFactory.getLogger(ResilientCache.class);

  private final Cache delegate;
  private final long retryAfterNanos;
  private final AtomicLong generation = new AtomicLong();
  private final ReadWriteLock evictions = new ReentrantReadWriteLock();
  private final ReentrantLock[] loads = new ReentrantLock[64];
  private volatile long openUntil; // System.nanoTime() until which the store is skipped; 0 = in use
  private volatile boolean missedEviction;

  ResilientCache(Cache delegate, Duration retryAfter) {
    this.delegate = delegate;
    this.retryAfterNanos = retryAfter.toNanos();
    for (int i = 0; i < loads.length; i++) loads[i] = new ReentrantLock();
  }

  @Override
  public String getName() {
    return delegate.getName();
  }

  @Override
  public Object getNativeCache() {
    return delegate.getNativeCache();
  }

  @Override
  public ValueWrapper get(Object key) {
    if (!usable()) return null;
    try {
      return delegate.get(key);
    } catch (RuntimeException e) {
      failed("get", e);
      return null;
    }
  }

  @Override
  public <T> T get(Object key, Class<T> type) {
    var hit = get(key);
    return hit == null ? null : type.cast(hit.get());
  }

  @Override
  @SuppressWarnings("unchecked")
  public <T> T get(Object key, Callable<T> loader) {
    var hit = get(key);
    if (hit != null) return (T) hit.get();
    var lock = loads[Math.floorMod(key.hashCode(), loads.length)];
    lock.lock();
    try {
      long started = generation.get();
      hit = get(key); // another thread may have loaded it while this one waited
      if (hit != null) return (T) hit.get();
      T value;
      try {
        value = loader.call();
      } catch (Exception e) {
        throw new ValueRetrievalException(key, loader, e);
      }
      store(key, value, started);
      return value;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public void put(Object key, Object value) {
    store(key, value, generation.get());
  }

  private void store(Object key, Object value, long loadedAtGeneration) {
    if (value == null) return;
    var read = evictions.readLock();
    read.lock();
    try {
      if (generation.get() != loadedAtGeneration || !usable()) return;
      delegate.put(key, value);
    } catch (RuntimeException e) {
      failed("put", e);
    } finally {
      read.unlock();
    }
  }

  // Evictions use the store's immediate variants: Cache#evict and Cache#clear may be deferred
  // (Spring Data Redis runs them asynchronously), and correctness here depends on them having
  // taken effect before the caller continues.
  @Override
  public void evict(Object key) {
    invalidate("evict", () -> delegate.evictIfPresent(key));
  }

  @Override
  public boolean evictIfPresent(Object key) {
    evict(key);
    return true;
  }

  @Override
  public void clear() {
    invalidate("clear", delegate::invalidate);
  }

  @Override
  public boolean invalidate() {
    clear();
    return true;
  }

  private void invalidate(String operation, Runnable action) {
    var write = evictions.writeLock();
    write.lock();
    try {
      generation.incrementAndGet();
      if (!usable()) {
        missedEviction = true;
        return;
      }
      action.run();
    } catch (RuntimeException e) {
      missedEviction = true;
      failed(operation, e);
    } finally {
      write.unlock();
    }
  }

  /** True when the store may be used; after an outage, clears missed evictions first. */
  private boolean usable() {
    long until = openUntil;
    if (until == 0) return true;
    if (System.nanoTime() - until < 0) return false;
    synchronized (this) {
      if (openUntil == 0) return true;
      try {
        if (missedEviction) delegate.invalidate();
        missedEviction = false;
        openUntil = 0;
        log.info("cache_recovered cache={}", getName());
        return true;
      } catch (RuntimeException e) {
        openUntil = System.nanoTime() + retryAfterNanos;
        return false;
      }
    }
  }

  private void failed(String operation, RuntimeException e) {
    boolean wasInUse = openUntil == 0;
    openUntil = System.nanoTime() + retryAfterNanos;
    if (wasInUse)
      log.warn(
          "cache_unavailable cache={} operation={} reason={} fallback=database retryInSeconds={}",
          getName(),
          operation,
          e.getClass().getSimpleName(),
          Duration.ofNanos(retryAfterNanos).toSeconds());
  }

  /** For tests and diagnostics: whether the store is currently being skipped. */
  boolean degraded() {
    return openUntil != 0;
  }
}
