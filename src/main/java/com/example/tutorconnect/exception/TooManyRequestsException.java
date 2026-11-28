package com.example.tutorconnect.exception;

import org.springframework.http.HttpStatus;

/** A 429 that also tells the client how long to wait (sent as Retry-After). */
public class TooManyRequestsException extends AppException {
  private final long retryAfterSeconds;

  public TooManyRequestsException(String message, long retryAfterSeconds) {
    super(HttpStatus.TOO_MANY_REQUESTS, message);
    this.retryAfterSeconds = retryAfterSeconds;
  }

  public long retryAfterSeconds() {
    return retryAfterSeconds;
  }

  /** "about 3 minutes" style wording for messages. */
  public static String describeWait(long seconds) {
    if (seconds < 60) return seconds + (seconds == 1 ? " second" : " seconds");
    long minutes = (seconds + 59) / 60;
    if (minutes < 60) return minutes + (minutes == 1 ? " minute" : " minutes");
    long hours = (minutes + 59) / 60;
    return hours + (hours == 1 ? " hour" : " hours");
  }
}
