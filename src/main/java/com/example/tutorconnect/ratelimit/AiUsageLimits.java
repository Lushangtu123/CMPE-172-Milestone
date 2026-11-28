package com.example.tutorconnect.ratelimit;

import static com.example.tutorconnect.exception.TooManyRequestsException.describeWait;

import com.example.tutorconnect.exception.TooManyRequestsException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Caps model calls per account so one user cannot run up Gemini cost or quota. */
@Component
public class AiUsageLimits {
  private final RateLimiter chatPerMinute;
  private final RateLimiter chatPerDay;
  private final RateLimiter remindersPerHour;

  public AiUsageLimits(
      @Value("${ai.rate-limit.chat-per-minute:10}") int chatPerMinute,
      @Value("${ai.rate-limit.chat-per-day:200}") int chatPerDay,
      @Value("${ai.rate-limit.reminders-per-hour:5}") int remindersPerHour) {
    this.chatPerMinute = new RateLimiter(chatPerMinute, Duration.ofMinutes(1));
    this.chatPerDay = new RateLimiter(chatPerDay, Duration.ofDays(1));
    this.remindersPerHour = new RateLimiter(remindersPerHour, Duration.ofHours(1));
  }

  public void chat(long userId) {
    String key = String.valueOf(userId);
    long daily = chatPerDay.retryAfterSeconds(key);
    if (daily > 0)
      throw new TooManyRequestsException(
          "You’ve reached today’s assistant limit. Try again in " + describeWait(daily) + ".", daily);
    long burst = chatPerMinute.acquire(key);
    if (burst > 0)
      throw new TooManyRequestsException(
          "You’re sending messages quickly. Try again in " + describeWait(burst) + ".", burst);
    chatPerDay.hit(key);
  }

  public void reminders(long userId) {
    long seconds = remindersPerHour.acquire(String.valueOf(userId));
    if (seconds > 0)
      throw new TooManyRequestsException(
          "Reminders were prepared recently. Try again in " + describeWait(seconds) + ".", seconds);
  }
}
