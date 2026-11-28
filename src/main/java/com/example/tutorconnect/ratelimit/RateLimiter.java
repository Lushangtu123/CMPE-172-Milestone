package com.example.tutorconnect.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-window counter per key, kept in memory. Good enough for a single instance; a
 * multi-instance deployment would move these counters to a shared store.
 */
public final class RateLimiter {
  private record Window(long startMillis, int count) {}

  private static final int EVICT_AT = 10_000;

  private final int limit;
  private final long windowMillis;
  private final Clock clock;
  private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

  public RateLimiter(int limit, Duration window, Clock clock) {
    if (limit < 1) throw new IllegalArgumentException("limit must be positive");
    this.limit = limit;
    this.windowMillis = window.toMillis();
    this.clock = clock;
  }

  public RateLimiter(int limit, Duration window) {
    this(limit, window, Clock.systemUTC());
  }

  /** Seconds until `key` may act again, or 0 if it is under its limit. Does not count. */
  public long retryAfterSeconds(String key) {
    long now = clock.millis();
    var w = windows.get(key);
    if (w == null || now - w.startMillis() >= windowMillis || w.count() < limit) return 0;
    return Math.max(1, (w.startMillis() + windowMillis - now + 999) / 1000);
  }

  /** Count one event for `key`. */
  public void hit(String key) {
    long now = clock.millis();
    if (windows.size() > EVICT_AT) windows.values().removeIf(w -> now - w.startMillis() >= windowMillis);
    windows.compute(
        key,
        (k, w) ->
            w == null || now - w.startMillis() >= windowMillis
                ? new Window(now, 1)
                : new Window(w.startMillis(), w.count() + 1));
  }

  /** Count one event unless the key is already limited; returns the wait in seconds, or 0. */
  public long acquire(String key) {
    long wait = retryAfterSeconds(key);
    if (wait == 0) hit(key);
    return wait;
  }

  public void reset(String key) {
    windows.remove(key);
  }
}
