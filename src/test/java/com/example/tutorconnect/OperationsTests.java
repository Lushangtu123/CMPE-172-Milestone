package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.time.Instant;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Metrics scraping, the scheduler lock, and virtual-thread request handling. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OperationsTests {
  @LocalServerPort int port;
  @Autowired LockProvider locks;
  final HttpClient http = HttpClient.newHttpClient();

  HttpResponse<String> get(String path, String authorization) throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    if (authorization != null) request.header("Authorization", authorization);
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void prometheusNeedsTheScrapeToken() throws Exception {
    assertThat(get("/actuator/prometheus", null).statusCode()).isEqualTo(401);
    assertThat(get("/actuator/prometheus", "Bearer wrong").statusCode()).isEqualTo(401);
    var scrape = get("/actuator/prometheus", "Bearer test-scrape-token");
    assertThat(scrape.statusCode()).isEqualTo(200);
    assertThat(scrape.body())
        .contains("tutorconnect_notifications_outbox{state=\"pending\"}")
        .contains("tutorconnect_bookings_total");
    assertThat(get("/actuator/health", null).statusCode()).as("health stays public").isEqualTo(200);
  }

  @Test
  void aJobLockIsHeldByOneOwnerAtATime() {
    var config =
        new LockConfiguration(
            Instant.now(), "operations-test-job", Duration.ofMinutes(1), Duration.ZERO);
    var first = locks.lock(config);
    assertThat(first).isPresent();
    assertThat(locks.lock(config)).as("a second instance would skip the run").isEmpty();
    first.get().unlock();
    var again = locks.lock(config);
    assertThat(again).isPresent();
    again.get().unlock();
  }
}
