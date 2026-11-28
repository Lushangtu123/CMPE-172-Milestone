package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.*;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Error format (RFC 9457), parameter validation, and the published API description. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = {"classpath:reset.sql", "classpath:seed.sql"})
class ApiContractTests {
  @LocalServerPort int port;
  final ObjectMapper json = new ObjectMapper();
  final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  String csrf = "";

  HttpResponse<String> send(String path, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
    if (body == null) request.GET();
    else
      request
          .header("Content-Type", "application/x-www-form-urlencoded")
          .header("X-CSRF-TOKEN", csrf)
          .POST(HttpRequest.BodyPublishers.ofString(body));
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  void signIn(String email) throws Exception {
    csrf = json.readTree(send("/api/session", null).body()).path("csrf").path("token").asText();
    assertThat(send("/login", "username=" + email + "&password=TutorDemo123%21").statusCode())
        .isEqualTo(204);
    csrf = json.readTree(send("/api/session", null).body()).path("csrf").path("token").asText();
  }

  JsonNode problem(HttpResponse<String> response, int status) throws Exception {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .startsWith("application/problem+json");
    var body = json.readTree(response.body());
    assertThat(body.path("status").asInt()).isEqualTo(status);
    assertThat(body.path("title").asText()).isNotBlank();
    assertThat(body.path("message").asText())
        .as("older clients read `message`")
        .isEqualTo(body.path("detail").asText());
    return body;
  }

  @Test
  void errorsAreProblemDetails() throws Exception {
    var unauthorized = problem(send("/api/customer/appointments", null), 401);
    assertThat(unauthorized.path("detail").asText()).isEqualTo("Please log in.");
    assertThat(unauthorized.path("instance").asText()).isEqualTo("/api/customer/appointments");

    var missing = problem(send("/api/slots/999999", null), 404);
    assertThat(missing.path("title").asText()).isEqualTo("Not Found");
    assertThat(missing.path("instance").asText()).isEqualTo("/api/slots/999999");
  }

  @Test
  void invalidParametersNameTheField() throws Exception {
    var body = problem(send("/api/slots?size=500&page=-1", null), 400);
    assertThat(body.path("errors").findValuesAsString("field")).contains("size", "page");

    signIn("maya.patel@example.com");
    var longMessage = problem(send("/api/customer/ai/chat", "message=" + "a".repeat(2001)), 400);
    assertThat(longMessage.path("detail").asText()).isEqualTo("Enter a message of 1 to 2000 characters.");
    var badId = problem(send("/api/customer/appointments", "slotId=0&serviceId=1"), 400);
    assertThat(badId.path("errors").get(0).path("field").asText()).isEqualTo("slotId");
  }

  @Test
  void tutorBiosAndAssistantStatusAreExposed() throws Exception {
    var catalog = json.readTree(send("/api/catalog", null).body());
    assertThat(catalog.path("providers").get(0).path("bio").asText()).isNotBlank();
    var slot = json.readTree(send("/api/slots?size=1", null).body()).path("items").get(0);
    assertThat(slot.path("providerBio").asText()).isNotBlank();
    var session = json.readTree(send("/api/session", null).body());
    assertThat(session.path("assistantAvailable").isBoolean()).isTrue();
    assertThat(session.path("assistantAvailable").asBoolean()).as("tests run without a model").isFalse();

    signIn("maya.patel@example.com");
    var offline = problem(send("/api/customer/ai/chat", "message=hello"), 503);
    assertThat(offline.path("detail").asText())
        .as("visitors never see server configuration")
        .contains("offline")
        .doesNotContain("GEMINI", "AI_ENABLED");
  }

  @Test
  void apiDescriptionIsPublishedForTheJsonApiOnly() throws Exception {
    var response = send("/v3/api-docs", null);
    assertThat(response.statusCode()).isEqualTo(200);
    var spec = json.readTree(response.body());
    assertThat(spec.path("info").path("title").asText()).isEqualTo("TutorConnect API");
    assertThat(spec.path("paths").has("/api/slots")).isTrue();
    assertThat(spec.path("paths").has("/api/customer/appointments")).isTrue();
    assertThat(spec.path("paths").has("/customer/assistant")).isFalse();
    assertThat(spec.path("paths").has("/internal/notifications")).isFalse();
    var size =
        spec.path("paths").path("/api/slots").path("get").path("parameters").findParents("name").stream()
            .filter(p -> p.path("name").asText().equals("size"))
            .findFirst()
            .orElseThrow();
    assertThat(size.path("schema").path("maximum").asInt()).isEqualTo(100);
  }

  @Test
  void swaggerUiIsServedWithItsOwnPolicy() throws Exception {
    var ui = send("/swagger-ui/index.html", null);
    assertThat(ui.statusCode()).isEqualTo(200);
    assertThat(ui.headers().firstValue("Content-Security-Policy").orElse(""))
        .contains("style-src 'self' 'unsafe-inline'", "script-src 'self';");
    assertThat(send("/login", null).headers().firstValue("Content-Security-Policy").orElse(""))
        .as("the rest of the app keeps the strict policy")
        .contains("style-src 'self';");
  }
}
