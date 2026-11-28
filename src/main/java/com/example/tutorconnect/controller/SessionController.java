package com.example.tutorconnect.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.example.tutorconnect.ai.AiChatService;
import com.example.tutorconnect.security.Account;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Session", description = "Current account and CSRF token")
@RestController
public class SessionController {
  public record PublicAccount(long id, String name, String email, String role) {}

  public record Csrf(String headerName, String token) {}

  /** `assistantAvailable` lets clients show the assistant as offline before anyone types. */
  public record SessionView(PublicAccount account, Csrf csrf, boolean assistantAvailable) {}

  private final AiChatService assistant;

  public SessionController(AiChatService assistant) {
    this.assistant = assistant;
  }

  @GetMapping("/api/session")
  public ResponseEntity<SessionView> session(
      @AuthenticationPrincipal Account account, CsrfToken csrf) {
    var user =
        account == null
            ? null
            : new PublicAccount(account.id(), account.name(), account.email(), account.role());
    // Resolving the deferred token creates a session; call again after login/logout rotation.
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new SessionView(
                user,
                new Csrf(csrf.getHeaderName(), csrf.getToken()),
                assistant.available()));
  }
}
