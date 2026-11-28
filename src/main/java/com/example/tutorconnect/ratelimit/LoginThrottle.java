package com.example.tutorconnect.ratelimit;

import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Slows password guessing: too many failed sign-ins for one email, or from one address, block
 * further attempts for a while. A successful sign-in clears that email's count.
 */
@Component
public class LoginThrottle {
  private final RateLimiter byEmail;
  private final RateLimiter byAddress;

  public LoginThrottle(
      @Value("${security.login.max-failures-per-email:5}") int perEmail,
      @Value("${security.login.max-failures-per-address:20}") int perAddress,
      @Value("${security.login.window:15m}") Duration window) {
    this.byEmail = new RateLimiter(perEmail, window);
    this.byAddress = new RateLimiter(perAddress, window);
  }

  /** Seconds to wait before another attempt, or 0 if allowed. */
  public long retryAfterSeconds(String email, String address) {
    return Math.max(byEmail.retryAfterSeconds(key(email)), byAddress.retryAfterSeconds(address));
  }

  public void failed(String email, String address) {
    byEmail.hit(key(email));
    byAddress.hit(address);
  }

  public void succeeded(String email) {
    byEmail.reset(key(email));
  }

  private static String key(String email) {
    return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
  }
}
