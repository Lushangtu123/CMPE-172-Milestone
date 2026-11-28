package com.example.tutorconnect.observability;

import com.example.tutorconnect.repository.NotificationOutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Notification backlog as gauges, read from the outbox table when metrics are scraped. */
@Component
class OutboxMetrics {
  OutboxMetrics(MeterRegistry registry, NotificationOutboxRepository outbox) {
    for (String state : new String[] {"PENDING", "FAILED"})
      Gauge.builder("tutorconnect.notifications.outbox", outbox, o -> o.count(state))
          .tag("state", state.toLowerCase())
          .description("Notifications in the outbox by state")
          .register(registry);
  }
}
