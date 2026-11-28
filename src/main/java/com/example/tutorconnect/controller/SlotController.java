package com.example.tutorconnect.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import com.example.tutorconnect.dto.ProviderDto;
import com.example.tutorconnect.dto.ServiceDto;
import com.example.tutorconnect.dto.SlotDto;
import com.example.tutorconnect.dto.SlotPage;
import com.example.tutorconnect.exception.AppException;
import com.example.tutorconnect.service.SlotService;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Sessions", description = "Public catalog and open session slots")
@RestController
public class SlotController {
  private final SlotService slots;

  public SlotController(SlotService slots) {
    this.slots = slots;
  }

  public record Catalog(List<ProviderDto> providers, List<ServiceDto> services) {}

  @GetMapping("/api/catalog")
  public Catalog catalog() {
    return new Catalog(slots.providers(), slots.services());
  }

  @GetMapping("/api/slots/{id}")
  public SlotDto slot(@PathVariable @Positive long id) {
    return slots.find(id);
  }

  @GetMapping("/api/slots")
  public SlotPage slots(
      @RequestParam(required = false) @Positive Long providerId,
      @RequestParam(required = false) @Positive Long serviceId,
      @RequestParam(required = false) LocalDate date,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") @PositiveOrZero int page,
      @RequestParam(defaultValue = "6") @Min(1) @Max(100) int size) {
    if (date != null && (from != null || to != null))
      throw new AppException(HttpStatus.BAD_REQUEST, "Use either date or from/to, not both.");
    return date != null
        ? slots.available(providerId, serviceId, date, page, size)
        : slots.available(providerId, serviceId, from, to, page, size);
  }
}
