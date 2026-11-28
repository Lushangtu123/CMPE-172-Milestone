package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.*;
import java.net.http.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Time format and range filtering of the public slot API, plus the Flyway state it runs on. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = {"classpath:reset.sql", "classpath:seed.sql"})
class SlotTimeApiTests {
  @LocalServerPort int port;
  @Autowired Flyway flyway;
  final ObjectMapper json = new ObjectMapper();
  final HttpClient http = HttpClient.newHttpClient();

  HttpResponse<String> get(String path) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json")
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  JsonNode slots(String query) throws Exception {
    var response = get("/api/slots" + query);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }

  @Test
  void timesCarryAnExplicitUtcOffset() throws Exception {
    var first = slots("").path("items").get(0);
    assertThat(first.path("startTime").asText()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d(:\\d\\d(\\.\\d+)?)?Z");
    assertThat(first.path("endTime").asText()).endsWith("Z");
  }

  @Test
  void rangeFilterIsHalfOpenOnStartTime() throws Exception {
    Instant now = Instant.now();
    var next36Hours = slots("?from=" + now + "&to=" + now.plus(36, ChronoUnit.HOURS));
    assertThat(next36Hours.path("total").asLong()).isEqualTo(1);
    assertThat(next36Hours.path("items").get(0).path("slotId").asLong()).isEqualTo(1);
    Instant slotOneStart = Instant.parse(next36Hours.path("items").get(0).path("startTime").asText());
    assertThat(slots("?from=" + slotOneStart + "&to=" + slotOneStart.plusSeconds(1)).path("total").asLong())
        .as("from is inclusive")
        .isEqualTo(1);
    assertThat(slots("?from=" + slotOneStart.minusSeconds(60) + "&to=" + slotOneStart).path("total").asLong())
        .as("to is exclusive")
        .isZero();
  }

  @Test
  void invalidRangesAreRejected() throws Exception {
    Instant now = Instant.now();
    assertThat(get("/api/slots?from=" + now + "&to=" + now).statusCode()).isEqualTo(400);
    assertThat(get("/api/slots?from=" + now + "&to=" + now.plus(40, ChronoUnit.DAYS)).statusCode())
        .isEqualTo(400);
    assertThat(get("/api/slots?date=2026-12-01&from=" + now).statusCode()).isEqualTo(400);
    assertThat(get("/api/slots?from=not-a-time").statusCode()).isEqualTo(400);
  }

  @Test
  void flywayAppliedTheBaselineAndTheIndex() {
    var versions =
        java.util.Arrays.stream(flyway.info().applied())
            .filter(m -> m.getVersion() != null)
            .map(m -> m.getVersion().getVersion())
            .toList();
    assertThat(versions).contains("1", "2");
  }
}
