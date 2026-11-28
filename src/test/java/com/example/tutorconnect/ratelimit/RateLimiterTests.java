package com.example.tutorconnect.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class RateLimiterTests {
  /** A clock the test moves by hand. */
  static final class TestClock extends Clock {
    Instant now = Instant.parse("2026-11-28T12:00:00Z");

    @Override
    public ZoneId getZone() {
      return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  @Test
  void blocksAtTheLimitAndReportsTheRemainingWait() {
    var clock = new TestClock();
    var limiter = new RateLimiter(2, Duration.ofMinutes(1), clock);
    assertThat(limiter.acquire("u1")).isZero();
    assertThat(limiter.acquire("u1")).isZero();
    clock.now = clock.now.plusSeconds(20);
    assertThat(limiter.acquire("u1")).isEqualTo(40);
    assertThat(limiter.acquire("u2")).as("keys are independent").isZero();
  }

  @Test
  void opensAgainWhenTheWindowEnds() {
    var clock = new TestClock();
    var limiter = new RateLimiter(1, Duration.ofMinutes(1), clock);
    limiter.hit("u1");
    assertThat(limiter.retryAfterSeconds("u1")).isEqualTo(60);
    clock.now = clock.now.plusSeconds(60);
    assertThat(limiter.retryAfterSeconds("u1")).isZero();
  }

  @Test
  void resetClearsAKey() {
    var limiter = new RateLimiter(1, Duration.ofMinutes(15), new TestClock());
    limiter.hit("maya@example.com");
    assertThat(limiter.retryAfterSeconds("maya@example.com")).isPositive();
    limiter.reset("maya@example.com");
    assertThat(limiter.retryAfterSeconds("maya@example.com")).isZero();
  }
}
