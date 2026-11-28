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
