package com.example.tutorconnect.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.example.tutorconnect.dto.*;
import com.example.tutorconnect.security.Account;
import com.example.tutorconnect.service.*;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The assistant's tools speak the customer's calendar and clock, not UTC. */
class AiBookingToolsTimeZoneTests {
  static final ZoneId LA = ZoneId.of("America/Los_Angeles");

  final SlotService slots = mock(SlotService.class);

  AiBookingTools tools(ZoneId zone) {
    return new AiBookingTools(
        new Account(7, "Maya", "maya@example.com", "x", "CUSTOMER"),
        new AiConversation(7),
        slots,
        mock(AppointmentService.class),
        mock(AiKnowledgeService.class),
        zone);
  }

  @Test
  void localDatesCoverWholeLocalDaysAndTimesReadInTheCustomersZone() {
    // 16:00 UTC on Nov 29 is 08:00 in Los Angeles (PST, UTC-8).
    var slot =
        new SlotDto(
            40L,
            13L,
            6L,
            "Elena Garcia",
            "Conversational Spanish",
            "Speaking practice",
            45,
            LocalDateTime.of(2026, 11, 29, 16, 0),
            LocalDateTime.of(2026, 11, 29, 16, 45),
            "OPEN",
            "bio");
    when(slots.available(any(), any(), any(Instant.class), any(Instant.class), eq(0), eq(50)))
        .thenReturn(new SlotPage(List.of(slot), 0, 50, 1));

    var result = tools(LA).checkAvailability("2026-11-29", "2026-11-30", null, null);

    // Nov 29 00:00 PST through the end of Nov 30 PST, as instants.
    verify(slots)
        .available(
            null,
            null,
            Instant.parse("2026-11-29T08:00:00Z"),
            Instant.parse("2026-12-01T08:00:00Z"),
            0,
            50);
    assertThat(result).singleElement().satisfies(s -> {
      assertThat(s.slotId()).isEqualTo(40);
      assertThat(s.time()).isEqualTo("Sun, Nov 29, 2026 · 08:00 – 08:45 PST");
    });
  }

  @Test
  void utcCustomersStillSeeUtc() {
    assertThat(
            tools(ZoneOffset.UTC)
                .when(LocalDateTime.of(2026, 11, 29, 16, 0), LocalDateTime.of(2026, 11, 29, 17, 0)))
        .isEqualTo("Sun, Nov 29, 2026 · 16:00 – 17:00 UTC");
  }

  @Test
  void aSessionCrossingLocalMidnightShowsBothDates() {
    // 07:30–08:30 UTC is 23:30–00:30 in Los Angeles.
    assertThat(
            tools(LA)
                .when(LocalDateTime.of(2026, 11, 29, 7, 30), LocalDateTime.of(2026, 11, 29, 8, 30)))
        .isEqualTo("Sat, Nov 28, 2026 · 23:30 – Sun, Nov 29, 2026 · 00:30 PST");
  }
}
