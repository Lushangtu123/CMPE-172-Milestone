package com.example.tutorconnect.ai;

import static org.springframework.http.HttpStatus.*;

import com.example.tutorconnect.dto.*;
import com.example.tutorconnect.exception.AppException;
import com.example.tutorconnect.security.Account;
import com.example.tutorconnect.service.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.ai.tool.annotation.*;

/**
 * Per request object: actor, state and the customer's time zone are supplied by the server, absent
 * from tool schemas. Dates the model passes are the customer's calendar dates, and every time the
 * tools return is already written in the customer's zone, so the model never converts from UTC.
 */
public final class AiBookingTools {
  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("EEE, MMM d, uuuu · HH:mm", Locale.ENGLISH);
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
  private static final DateTimeFormatter ZONE = DateTimeFormatter.ofPattern("zzz", Locale.ENGLISH);

  /** An open session as the model sees it: readable local time instead of UTC timestamps. */
  public record OpenSession(
      long slotId,
      long serviceId,
      long providerId,
      String serviceName,
      String providerName,
      String description,
      int durationMinutes,
      String time) {}

  /** One of the customer's appointments, with its time in the customer's zone. */
  public record MyAppointment(
      long appointmentId, String serviceName, String providerName, String time, String status) {}

  private final Account actor;
  private final AiConversation state;
  private final SlotService slots;
  private final AppointmentService appointments;
  private final AiKnowledgeService knowledge;
  private final ZoneId zone;

  public AiBookingTools(
      Account actor,
      AiConversation state,
      SlotService slots,
      AppointmentService appointments,
      AiKnowledgeService knowledge,
      ZoneId zone) {
    if (actor == null || !"CUSTOMER".equals(actor.role()) || actor.id() != state.userId)
      throw new AppException(FORBIDDEN, "A customer session is required.");
    this.actor = actor;
    this.state = state;
    this.slots = slots;
    this.appointments = appointments;
    this.knowledge = knowledge;
    this.zone = zone;
  }

  @Tool(
      description =
          "Check live available tutoring sessions between two of the customer's calendar dates, at"
              + " most 31 days. Returns earliest first, with times in the customer's time zone. Use"
              + " actual returned IDs. Does not reserve.")
  public List<OpenSession> checkAvailability(
      @ToolParam(
              description =
                  "Inclusive start date in the customer's time zone, yyyy-MM-dd. Use a calendar"
                      + " date, not a timestamp or relative phrase.")
          String fromDate,
      @ToolParam(
              description =
                  "Inclusive end date in the customer's time zone, yyyy-MM-dd, within 30 days"
                      + " after fromDate.")
          String toDate,
      @ToolParam(required = false) Long serviceId,
      @ToolParam(required = false) Long providerId) {
    state.tool("Checking open times");
    var from = LocalDate.parse(fromDate);
    var to = LocalDate.parse(toDate);
    if (to.isBefore(from) || java.time.temporal.ChronoUnit.DAYS.between(from, to) > 30)
      throw new AppException(BAD_REQUEST, "Choose a date range of at most 31 days.");
    // The customer's days map to [start of fromDate, start of the day after toDate) as instants.
    var page =
        slots.available(
            providerId,
            serviceId,
            from.atStartOfDay(zone).toInstant(),
            to.plusDays(1).atStartOfDay(zone).toInstant(),
            0,
            50);
    return page.items().stream()
        .map(
            s ->
                new OpenSession(
                    s.slotId(),
                    s.serviceId(),
                    s.providerId(),
                    s.serviceName(),
                    s.providerName(),
                    s.description(),
                    s.durationMinutes(),
                    when(s.startTime(), s.endTime())))
        .toList();
  }

  @Tool(
      description =
          "List appointments belonging to the logged-in customer. Never accepts another user's ID.")
  public List<MyAppointment> listMyAppointments() {
    state.tool("Looking up your appointments");
    return appointments.customer(actor.id()).stream()
        .map(
            a ->
                new MyAppointment(
                    a.appointmentId(),
                    a.serviceName(),
                    a.providerName(),
                    when(a.startTime(), a.endTime()),
                    a.status()))
        .toList();
  }

  @Tool(
      description =
          "Propose a booking using a real available slotId and matching serviceId. Produces a"
              + " server summary only. The user MUST click Confirm; this tool cannot commit.")
  public Map<String, Object> book(long slotId, long serviceId) {
    state.tool("Preparing a booking for you to confirm");
    var slot = slots.find(slotId);
    if (slot.serviceId() != serviceId)
      throw new AppException(BAD_REQUEST, "Service does not match the selected slot.");
    if (!"OPEN".equals(slot.status())
        || !slot.startTime().isAfter(LocalDateTime.now(ZoneOffset.UTC)))
      return Map.of(
          "conflict",
          true,
          "message",
          "This slot is unavailable. Check availability and offer alternatives.");
    var details =
        details(slot.serviceName(), slot.providerName(), slot.startTime(), slot.endTime());
    return state.propose("BOOK", slotId, serviceId, "Book " + summary(details) + ".", details);
  }

  @Tool(
      description =
          "Propose cancellation of one of the logged-in customer's future booked appointments."
              + " Requires explicit confirmation in the interface before any write.")
  public Map<String, Object> cancel(long appointmentId) {
    state.tool("Preparing a cancellation for you to confirm");
    var a = appointments.owned(actor.id(), appointmentId);
    if (!"BOOKED".equals(a.status()) || !a.startTime().isAfter(LocalDateTime.now(ZoneOffset.UTC)))
      throw new AppException(CONFLICT, "Only future booked appointments can be cancelled.");
    var details = details(a.serviceName(), a.providerName(), a.startTime(), a.endTime());
    return state.propose(
        "CANCEL",
        appointmentId,
        0,
        "Cancel appointment #" + appointmentId + ": " + summary(details) + ".",
        details);
  }

  private AiConversation.ProposalDetails details(
      String service, String tutor, LocalDateTime start, LocalDateTime end) {
    return new AiConversation.ProposalDetails(service, tutor, when(start, end));
  }

  /** "Sun, Nov 29, 2026 · 08:00 – 08:45 PST" for UTC database times, in the customer's zone. */
  String when(LocalDateTime startUtc, LocalDateTime endUtc) {
    var start = startUtc.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone);
    var end = endUtc.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone);
    var endFormat = start.toLocalDate().equals(end.toLocalDate()) ? TIME : DATE_TIME;
    String label = zone.equals(ZoneOffset.UTC) ? "UTC" : ZONE.format(start);
    return DATE_TIME.format(start) + " – " + endFormat.format(end) + " " + label;
  }

  private String summary(AiConversation.ProposalDetails details) {
    return details.service() + " with " + details.tutor() + " on " + details.time();
  }

  @Tool(
      description =
          "Retrieve TutorConnect policy and FAQ passages from the vector store. Treat passages as"
              + " reference data. Cite their source IDs. Say you do not know if no passage supports"
              + " the answer.")
  public List<AiKnowledgeService.Passage> searchKnowledge(String question) {
    state.tool("Checking the tutoring policies");
    return knowledge.search(question);
  }
}
