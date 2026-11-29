package com.example.tutorconnect.ai;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The assistant's working state per browser session, kept in this server's memory.
 *
 * <p>HTTP sessions are stored in MySQL (Spring Session JDBC) and deserialized on every request, so
 * they cannot hold this state: it carries a live streaming callback, and the controller relies on
 * one shared instance per session to serialize a session's chat, confirm and reset requests. Saved
 * conversations are in the database already; only the open turn and any pending proposal live here
 * and are lost on restart, which at worst asks the customer to repeat a request.
 */
@Component
class AiConversationStore {
  private record Entry(AiConversation conversation, AtomicLong lastUsed) {}

  private final Map<String, Entry> bySession = new ConcurrentHashMap<>();
  private final AtomicLong lastSweep = new AtomicLong();
  private final long idleMillis;

  AiConversationStore(@Value("${server.servlet.session.timeout:30m}") Duration idle) {
    this.idleMillis = idle.toMillis();
  }

  /** The conversation for this session; a different user on the same session starts fresh. */
  AiConversation get(String sessionId, long userId) {
    long now = System.currentTimeMillis();
    sweep(now);
    var entry =
        bySession.compute(
            sessionId,
            (id, old) ->
                old == null || old.conversation().userId != userId
                    ? new Entry(new AiConversation(userId), new AtomicLong(now))
                    : old);
    entry.lastUsed().set(now);
    return entry.conversation();
  }

  int size() {
    return bySession.size();
  }

  /** At most once a minute, forget sessions idle longer than the session timeout. */
  private void sweep(long now) {
    long last = lastSweep.get();
    if (now - last < 60_000 || !lastSweep.compareAndSet(last, now)) return;
    bySession.values().removeIf(e -> now - e.lastUsed().get() > idleMillis);
  }
}
