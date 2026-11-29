package com.example.tutorconnect.ai;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import com.example.tutorconnect.exception.AppException;
import com.example.tutorconnect.ratelimit.AiUsageLimits;
import com.example.tutorconnect.security.Account;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Tag(name = "AI assistant", description = "Customer assistant chat and saved conversations")
@Controller
public class AiController {
  private static final Logger log = LoggerFactory.getLogger(AiController.class);
  private final AiChatService chat;
  private final AiChatHistory historyStore;
  private final AiUsageLimits limits;
  private static final String MESSAGE_RULE = "Enter a message of 1 to 2000 characters.";
  private static final int HISTORY_PAGE_SIZE = 20;

  public AiController(AiChatService chat, AiChatHistory historyStore, AiUsageLimits limits) {
    this.chat = chat;
    this.historyStore = historyStore;
    this.limits = limits;
  }

  private AiConversation state(HttpSession session, Account actor) {
    synchronized (session) {
      var s = (AiConversation) session.getAttribute("aiConversation");
      if (s == null || s.userId != actor.id()) {
        s = new AiConversation(actor.id());
        session.setAttribute("aiConversation", s);
      }
      return s;
    }
  }

  @GetMapping("/customer/assistant")
  String page(@AuthenticationPrincipal Account actor, Model model) {
    model.addAttribute("account", actor);
    model.addAttribute("currentPath", "/customer/assistant");
    model.addAttribute("recentChats", historyStore.recent(actor.id(), 5, 0));
    return "assistant";
  }

  @GetMapping("/customer/assistant/history")
  String savedChats(
      @AuthenticationPrincipal Account actor,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    if (page < 0) throw new AppException(HttpStatus.BAD_REQUEST, "Invalid history page.");
    var threads =
        historyStore.recent(actor.id(), HISTORY_PAGE_SIZE + 1, (long) page * HISTORY_PAGE_SIZE);
    model.addAttribute("threads", threads.stream().limit(HISTORY_PAGE_SIZE).toList());
    model.addAttribute("page", page);
    model.addAttribute("hasNext", threads.size() > HISTORY_PAGE_SIZE);
    model.addAttribute("account", actor);
    model.addAttribute("currentPath", "/customer/assistant");
    return "assistant-history";
  }

  @GetMapping("/customer/assistant/history/{threadId}")
  String savedChat(
      @AuthenticationPrincipal Account actor, @PathVariable @Positive long threadId, Model model) {
    model.addAttribute("transcript", historyStore.transcript(actor.id(), threadId));
    model.addAttribute("account", actor);
    model.addAttribute("currentPath", "/customer/assistant");
    return "assistant-history";
  }

  @PostMapping("/api/customer/ai/chat")
  @ResponseBody
  Map<String, Object> chat(
      @AuthenticationPrincipal Account actor,
      HttpSession session,
      @RequestParam
          @NotBlank(message = MESSAGE_RULE)
          @Size(max = 2000, message = MESSAGE_RULE)
          String message,
          @RequestParam(required = false) String timeZone) {
    limits.chat(actor.id());
    var s = state(session, actor);
    synchronized (s) {
      return chat.chat(actor, s, message, AiChatService.zone(timeZone));
    }
  }

  /**
   * Streams one reply as Server-Sent Events: `activity` (a tool step started), `delta` (more
   * reply text), then `done` (the same conversation view as POST /chat) or `error` ({status,
   * detail}). Validation, rate limits and the offline check answer before the stream opens.
   */
  @PostMapping(path = "/api/customer/ai/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @ResponseBody
  SseEmitter chatStream(
      @AuthenticationPrincipal Account actor,
      HttpSession session,
      HttpServletResponse response,
      @RequestParam
          @NotBlank(message = MESSAGE_RULE)
          @Size(max = 2000, message = MESSAGE_RULE)
          String message,
          @RequestParam(required = false) String timeZone) {
    if (!chat.available())
      throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, AiChatService.OFFLINE_MESSAGE);
    limits.chat(actor.id());
    var s = state(session, actor);
    // Ask proxies (nginx, Vercel) not to buffer, so text reaches the browser as it is written.
    response.setHeader("X-Accel-Buffering", "no");
    response.setHeader("Cache-Control", "no-cache");
    var emitter = new SseEmitter(180_000L);
    var events = new Events(emitter);
    Thread.ofVirtual()
        .name("ai-stream-", 0)
        .start(
            () -> {
              synchronized (s) {
                try {
                  var view =
                      chat.chatStream(
                          actor,
                          s,
                          message,
                          AiChatService.zone(timeZone),
                          new AiChatService.StreamListener() {
                            public void delta(String text) {
                              events.send("delta", Map.of("text", text));
                            }

                            public void activity(String label) {
                              events.send("activity", Map.of("label", label));
                            }
                          });
                  events.send("done", view);
                } catch (AppException e) {
                  events.send(
                      "error", Map.of("status", e.status().value(), "detail", e.getMessage()));
                } catch (RuntimeException e) {
                  log.warn("ai_stream_failed category={}", e.getClass().getSimpleName());
                  events.send(
                      "error",
                      Map.of(
                          "status",
                          503,
                          "detail",
                          "AI is temporarily unavailable. Your appointments have not changed."));
                } finally {
                  events.complete();
                }
              }
            });
    return emitter;
  }

  /** Sends while the client listens; after a disconnect the reply still finishes and is saved. */
  private static final class Events {
    private final SseEmitter emitter;
    private volatile boolean open = true;

    Events(SseEmitter emitter) {
      this.emitter = emitter;
      emitter.onCompletion(() -> open = false);
      emitter.onTimeout(() -> open = false);
      emitter.onError(e -> open = false);
    }

    void send(String name, Object data) {
      if (!open) return;
      try {
        emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
      } catch (IOException | IllegalStateException e) {
        open = false;
      }
    }

    void complete() {
      if (open) emitter.complete();
    }
  }

  @GetMapping("/api/customer/ai/conversations")
  @ResponseBody
  Map<String, Object> conversations(
      @AuthenticationPrincipal Account actor,
      @RequestParam(defaultValue = "0") @PositiveOrZero int page) {
    if (page < 0) throw new AppException(HttpStatus.BAD_REQUEST, "Invalid history page.");
    var threads =
        historyStore.recent(actor.id(), HISTORY_PAGE_SIZE + 1, (long) page * HISTORY_PAGE_SIZE);
    return Map.of(
        "items",
        threads.stream().limit(HISTORY_PAGE_SIZE).toList(),
        "page",
        page,
        "hasNext",
        threads.size() > HISTORY_PAGE_SIZE);
  }

  @GetMapping("/api/customer/ai/conversations/{threadId}")
  @ResponseBody
  AiChatHistory.Transcript conversation(
      @AuthenticationPrincipal Account actor, @PathVariable @Positive long threadId) {
    return historyStore.transcript(actor.id(), threadId);
  }

  @GetMapping("/api/customer/ai/history")
  @ResponseBody
  Map<String, Object> history(@AuthenticationPrincipal Account actor, HttpSession session) {
    var s = state(session, actor);
    synchronized (s) {
      return s.view();
    }
  }

  @PostMapping("/api/customer/ai/confirm")
  @ResponseBody
  Map<String, Object> confirm(
      @AuthenticationPrincipal Account actor, HttpSession session, @RequestParam @NotBlank String token) {
    var s = state(session, actor);
    synchronized (s) {
      return chat.confirm(actor, s, token);
    }
  }

  @PostMapping("/api/customer/ai/discard")
  @ResponseBody
  Map<String, Object> discard(@AuthenticationPrincipal Account actor, HttpSession session) {
    var s = state(session, actor);
    synchronized (s) {
      s.pending = null;
      return s.view();
    }
  }

  @PostMapping("/api/customer/ai/reset")
  @ResponseBody
  Map<String, Object> reset(@AuthenticationPrincipal Account actor, HttpSession session) {
    var s = state(session, actor);
    synchronized (s) {
      s.reset();
      return s.view();
    }
  }
}
