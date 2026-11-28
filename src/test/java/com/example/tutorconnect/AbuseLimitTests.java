package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.*;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.ObjectMapper;

/** Rate limits and security headers, with low limits in a context of their own. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(
    properties = {
      "ai.rate-limit.chat-per-minute=2",
      "ai.rate-limit.reminders-per-hour=1",
      "security.login.max-failures-per-email=3"
    })
@Sql(scripts = {"classpath:reset.sql", "classpath:seed.sql"})
class AbuseLimitTests {
  @LocalServerPort int port;
  final ObjectMapper json = new ObjectMapper();

  class Browser {
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    String token = "";

    HttpResponse<String> request(String path, String body) throws Exception {
      var request =
          HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
              .header("Accept", "application/json");
      if (body == null) request.GET();
      else
        request
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("X-CSRF-TOKEN", token)
            .POST(HttpRequest.BodyPublishers.ofString(body));
      return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    void session() throws Exception {
      token = json.readTree(request("/api/session", null).body()).path("csrf").path("token").asText();
    }

    HttpResponse<String> signIn(String email, String password) throws Exception {
      session();
      var response = request("/login", "username=" + email + "&password=" + password);
      session();
      return response;
    }
  }

  @Test
  void repeatedFailedSignInsLockThatEmailEvenWithTheRightPassword() throws Exception {
    var b = new Browser();
    for (int i = 0; i < 3; i++)
      assertThat(b.signIn("sam.rivera@example.com", "wrong").statusCode()).isEqualTo(401);
    var locked = b.signIn("sam.rivera@example.com", "TutorDemo123%21");
    assertThat(locked.statusCode()).isEqualTo(429);
    assertThat(locked.headers().firstValue("Retry-After")).isPresent();
    assertThat(json.readTree(locked.body()).path("message").asText())
        .startsWith("Too many sign-in attempts");
    assertThat(b.signIn("jordan.lee@example.com", "TutorDemo123%21").statusCode())
        .as("other accounts are unaffected")
        .isEqualTo(204);
  }

  @Test
  void aiChatIsLimitedPerAccount() throws Exception {
    var b = new Browser();
    assertThat(b.signIn("maya.patel@example.com", "TutorDemo123%21").statusCode()).isEqualTo(204);
    for (int i = 0; i < 2; i++)
      assertThat(b.request("/api/customer/ai/chat", "message=hello").statusCode()).isNotEqualTo(429);
    var limited = b.request("/api/customer/ai/chat", "message=hello");
    assertThat(limited.statusCode()).isEqualTo(429);
    assertThat(limited.headers().firstValue("Retry-After").map(Long::parseLong).orElse(0L))
        .isBetween(1L, 60L);
  }

  @Test
  void tutorReminderRunsAreLimited() throws Exception {
    var b = new Browser();
    assertThat(b.signIn("priya.shah@example.com", "TutorDemo123%21").statusCode()).isEqualTo(204);
    assertThat(b.request("/api/provider/ai/reminders/run", "").statusCode()).isNotEqualTo(429);
    assertThat(b.request("/api/provider/ai/reminders/run", "").statusCode()).isEqualTo(429);
  }

  @Test
  void pagesSendSecurityHeaders() throws Exception {
    var headers = new Browser().request("/login", null).headers();
    assertThat(headers.firstValue("Content-Security-Policy").orElse(""))
        .contains("default-src 'self'", "frame-ancestors 'none'", "object-src 'none'");
    assertThat(headers.firstValue("Referrer-Policy")).hasValue("strict-origin-when-cross-origin");
    assertThat(headers.firstValue("Permissions-Policy").orElse("")).contains("camera=()");
    assertThat(headers.firstValue("X-Content-Type-Options")).hasValue("nosniff");
  }
}
