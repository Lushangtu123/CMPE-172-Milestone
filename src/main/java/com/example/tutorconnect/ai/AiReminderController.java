package com.example.tutorconnect.ai;

import com.example.tutorconnect.ratelimit.AiUsageLimits;
import com.example.tutorconnect.security.Account;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class AiReminderController {
  private final AiReminderService reminders;
  private final AiUsageLimits limits;

  public AiReminderController(AiReminderService reminders, AiUsageLimits limits) {
    this.reminders = reminders;
    this.limits = limits;
  }

  @PostMapping("/api/provider/ai/reminders/run")
  public AiReminderService.Result run(@AuthenticationPrincipal Account actor) {
    limits.reminders(actor.id());
    return reminders.run(actor.id());
  }
}
