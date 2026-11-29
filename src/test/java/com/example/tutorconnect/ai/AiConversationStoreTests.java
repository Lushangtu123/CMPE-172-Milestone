package com.example.tutorconnect.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AiConversationStoreTests {
  final AiConversationStore store = new AiConversationStore(Duration.ofMinutes(30));

  @Test
  void aSessionKeepsOneConversationSoItsRequestsShareALock() {
    var first = store.get("session-a", 7);
    assertThat(store.get("session-a", 7)).isSameAs(first);
    assertThat(store.get("session-b", 7)).as("another browser").isNotSameAs(first);
  }

  @Test
  void anotherUserOnTheSameSessionStartsFresh() {
    var maya = store.get("session-a", 7);
    maya.add("user", "private question");
    var sam = store.get("session-a", 8);
    assertThat(sam).isNotSameAs(maya);
    assertThat(sam.view().get("messages")).asList().isEmpty();
  }
}
