import { describe, expect, it } from "vitest";
import { startsIn } from "./ui";

const now = Date.parse("2026-11-28T12:00:00Z");

describe("startsIn", () => {
  it("returns null once the session has started", () => {
    expect(startsIn("2026-11-28T12:00:00", now)).toBeNull();
    expect(startsIn("2026-11-28T11:00:00", now)).toBeNull();
  });
  it("uses minutes, hours, then days", () => {
    expect(startsIn("2026-11-28T12:20:00", now)).toBe("Starts in 20 minutes");
    expect(startsIn("2026-11-28T15:00:00", now)).toBe("Starts in 3 hours");
    expect(startsIn("2026-11-29T12:00:00", now)).toBe("Starts tomorrow");
    expect(startsIn("2026-12-01T12:00:00", now)).toBe("Starts in 3 days");
  });
  it("treats API times without a zone as UTC", () => {
    expect(startsIn("2026-11-28T13:00:00Z", now)).toBe("Starts in 1 hour");
  });
});

describe("local time formatting", () => {
  it("shows API times in the requested zone with its name", async () => {
    const { dateTime, dateParts } = await import("./ui");
    expect(dateTime("2026-11-30T18:15:00", "America/Los_Angeles")).toBe(
      "Nov 30, 2026, 10:15 AM PST",
    );
    expect(dateParts("2026-11-30T02:00:00", "America/New_York")).toEqual({
      month: "Nov",
      day: 29,
      time: "9:00 PM EST",
      weekday: "Sunday",
    });
    expect(dateTime("2026-11-30T18:15:00Z", "UTC")).toBe(
      "Nov 30, 2026, 6:15 PM UTC",
    );
  });
});
