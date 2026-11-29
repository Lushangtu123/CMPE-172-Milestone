package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.*;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import tools.jackson.databind.ObjectMapper;

/** Sign-ins are stored in the database (Spring Session JDBC), so a deploy or restart keeps them. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionPersistenceTests {
  static final String EMAIL = "sam.rivera@example.com";

  @LocalServerPort int port;
  @Autowired FindByIndexNameSessionRepository<? extends Session> sessions;
  final ObjectMapper json = new ObjectMapper();

  String sessionCookie(HttpTestClient client) {
    return ((CookieManager) client.http.cookieHandler().orElseThrow())
        .getCookieStore().getCookies().stream()
            .filter(c -> c.getName().equals("SESSION"))
            .findFirst()
            .orElseThrow()
            .getValue();
  }

  @Test
  void signInIsStoredInTheDatabaseAndWorksFromTheCookieAlone() throws Exception {
    var browser = new HttpTestClient(port);
    browser.login(EMAIL);
    assertThat(sessions.findByPrincipalName(EMAIL)).as("stored under the signed-in email").isNotEmpty();

    // A different client that only carries the cookie: nothing about the sign-in is in its memory,
    // just as after a restart, so the server must load the sign-in from the database.
    var other = HttpClient.newHttpClient();
    var response =
        other.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/session"))
                .header("Cookie", "SESSION=" + sessionCookie(browser))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(json.readTree(response.body()).path("account").path("email").asText())
        .isEqualTo(EMAIL);
  }

  @Test
  void signingOutDeletesTheStoredSession() throws Exception {
    var browser = new HttpTestClient(port);
    browser.login(EMAIL);
    var stored = sessions.findByPrincipalName(EMAIL).keySet();
    assertThat(stored).isNotEmpty();
    assertThat(browser.post("/logout", "").statusCode()).isEqualTo(302);
    assertThat(sessions.findByPrincipalName(EMAIL).keySet())
        .as("this browser's stored session is gone")
        .hasSizeLessThan(stored.size());
  }
}
