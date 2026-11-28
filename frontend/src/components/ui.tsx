import { useId, type ReactNode } from "react";

export function ErrorNotice({
  message,
  retry,
}: {
  message: string;
  retry?: () => void;
}) {
  return message ? (
    <div className="notice error" role="alert">
      <span>{message}</span>
      {retry && (
        <button className="text-button" onClick={retry}>
          Try again
        </button>
      )}
    </div>
  ) : null;
}
export function Loading() {
  return (
    <div className="loading" role="status">
      <span className="spinner" />
      Loading…
    </div>
  );
}
export function Empty({
  title,
  icon,
  children,
}: {
  title: string;
  icon?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <div className="empty">
      <span className="empty-symbol" aria-hidden="true">
        {icon ?? "↗"}
      </span>
      <h2>{title}</h2>
      {children}
    </div>
  );
}
export function Badge({ children }: { children: string }) {
  return (
    <span className={`badge ${children.toLowerCase()}`}>
      {children.toLowerCase()}
    </span>
  );
}
export function dateTime(raw: string) {
  return new Intl.DateTimeFormat("en-US", {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone: "UTC",
  }).format(new Date(raw.endsWith("Z") ? raw : raw + "Z"));
}
function utc(raw: string) {
  return new Date(raw.endsWith("Z") ? raw : raw + "Z");
}
/** "Starts in 3 hours" style label, or null once the time has passed. */
export function startsIn(raw: string, now = Date.now()) {
  const diff = utc(raw).getTime() - now;
  if (diff <= 0) return null;
  const format = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
  const minutes = Math.round(diff / 60_000);
  if (minutes < 60)
    return `Starts ${format.format(Math.max(minutes, 1), "minute")}`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `Starts ${format.format(hours, "hour")}`;
  return `Starts ${format.format(Math.round(hours / 24), "day")}`;
}
/** Download an .ics file so the session can be added to any calendar app. */
export function downloadCalendarEvent(event: {
  id: number;
  title: string;
  start: string;
  end: string;
}) {
  const stamp = (d: Date) =>
    d
      .toISOString()
      .replace(/[-:]/g, "")
      .replace(/\.\d{3}/, "");
  const text = (value: string) => value.replace(/([\\,;])/g, "\\$1");
  const ics = [
    "BEGIN:VCALENDAR",
    "VERSION:2.0",
    "PRODID:-//TutorConnect//Appointments//EN",
    "BEGIN:VEVENT",
    `UID:appointment-${event.id}@tutorconnect`,
    `DTSTAMP:${stamp(new Date())}`,
    `DTSTART:${stamp(utc(event.start))}`,
    `DTEND:${stamp(utc(event.end))}`,
    `SUMMARY:${text(event.title)}`,
    "END:VEVENT",
    "END:VCALENDAR",
    "",
  ].join("\r\n");
  const url = URL.createObjectURL(new Blob([ics], { type: "text/calendar" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `tutorconnect-appointment-${event.id}.ics`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}
export function dateParts(raw: string) {
  const date = new Date(raw.endsWith("Z") ? raw : raw + "Z");
  return {
    month: date.toLocaleDateString("en-US", {
      month: "short",
      timeZone: "UTC",
    }),
    day: date.getUTCDate(),
    time: date.toLocaleTimeString("en-US", {
      hour: "numeric",
      minute: "2-digit",
      timeZone: "UTC",
    }),
    weekday: date.toLocaleDateString("en-US", {
      weekday: "long",
      timeZone: "UTC",
    }),
  };
}
export function ConfirmDialog({
  title,
  children,
  busy,
  onConfirm,
  onClose,
  label = "Confirm",
}: {
  title: string;
  children: ReactNode;
  busy: boolean;
  onConfirm: () => void;
  onClose: () => void;
  label?: string;
}) {
  const id = useId();
  return (
    <dialog
      open
      aria-modal="true"
      aria-labelledby={id}
      ref={(node) => {
        if (node && !node.matches(":modal")) {
          node.close();
          node.showModal();
        }
      }}
      onCancel={(e) => {
        if (busy) e.preventDefault();
        else onClose();
      }}
    >
      <h2 id={id}>{title}</h2>
      {children}
      <div className="actions">
        <button disabled={busy} onClick={onConfirm}>
          {busy ? "Working…" : label}
        </button>
        <button className="secondary" disabled={busy} onClick={onClose}>
          Go back
        </button>
      </div>
    </dialog>
  );
}
