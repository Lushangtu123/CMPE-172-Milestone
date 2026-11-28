import { useState } from "react";
import { Avatar } from "../components/Avatar";
import { Link } from "react-router-dom";
import { api } from "../lib/api";
import { useResource } from "../lib/useResource";
import type { Appointment } from "../lib/types";
import {
  Badge,
  ConfirmDialog,
  dateParts,
  dateTime,
  downloadCalendarEvent,
  Empty,
  ErrorNotice,
  startsIn,
  utc,
} from "../components/ui";
import {
  ArrowUpRightIcon,
  CalendarIcon,
  SparkleIcon,
} from "../components/icons";
import { AppointmentListSkeleton } from "../components/skeletons";
import { useToast } from "../components/toast";

export function AppointmentRows({
  items,
  provider = false,
  onCancel,
}: {
  items: Appointment[];
  provider?: boolean;
  onCancel?: (item: Appointment) => void;
}) {
  return (
    <div className="appointment-list">
      {items.map((item) => {
        const date = dateParts(item.startTime);
        const countdown =
          item.status === "BOOKED" ? startsIn(item.startTime) : null;
        return (
          <article className="appointment-row" key={item.appointmentId}>
            <div className="date-tile">
              <span>{date.month}</span>
              <b>{date.day}</b>
            </div>
            <div className="appointment-info">
              <span className="row-reference">
                APPOINTMENT #{item.appointmentId}
              </span>
              <h3>{item.serviceName}</h3>
              <p className="row-meta">
                <Avatar
                  name={provider ? item.customerName : item.providerName}
                  size="sm"
                />
                {provider ? item.customerName : item.providerName}{" "}
                <span>·</span> {dateTime(item.startTime)}
              </p>
              {countdown && <span className="countdown">{countdown}</span>}
            </div>
            <Badge>{item.status}</Badge>
            {countdown && (
              <div className="row-actions">
                <button
                  className="secondary small"
                  onClick={() =>
                    downloadCalendarEvent({
                      id: item.appointmentId,
                      title: `${item.serviceName} with ${
                        provider ? item.customerName : item.providerName
                      }`,
                      start: item.startTime,
                      end: item.endTime,
                    })
                  }
                >
                  <CalendarIcon /> Add to calendar
                </button>
                {onCancel && (
                  <button
                    className="text-button danger-text"
                    onClick={() => onCancel(item)}
                  >
                    Cancel
                  </button>
                )}
              </div>
            )}
          </article>
        );
      })}
    </div>
  );
}
export function Appointments() {
  const resource = useResource<Appointment[]>("/api/customer/appointments", {
    keepPrevious: true,
  });
  const toast = useToast();
  const [tab, setTab] = useState("upcoming");
  const [cancel, setCancel] = useState<Appointment | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const byStart = (a: Appointment, b: Appointment) =>
    utc(a.startTime).getTime() - utc(b.startTime).getTime();
  const upcoming = (resource.data ?? [])
    .filter((a) => a.status === "BOOKED")
    .sort(byStart);
  const history = (resource.data ?? [])
    .filter((a) => a.status !== "BOOKED")
    .sort((a, b) => byStart(b, a));
  // Upcoming sessions split into the next seven days and everything after.
  const weekEnd = Date.now() + 7 * 86_400_000;
  const groups = [
    {
      title: "Next 7 days",
      items: upcoming.filter((a) => utc(a.startTime).getTime() < weekEnd),
    },
    {
      title: "Later",
      items: upcoming.filter((a) => utc(a.startTime).getTime() >= weekEnd),
    },
  ].filter((g) => g.items.length > 0);
  async function confirmCancel() {
    if (!cancel) return;
    setBusy(true);
    setError("");
    try {
      await api(`/api/customer/appointments/${cancel.appointmentId}/cancel`, {
        data: {},
      });
      setCancel(null);
      resource.reload();
      toast(`${cancel.serviceName} is cancelled. The time is open again.`);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <section className="page-heading">
        <div>
          <h1>
            Your learning, <em>on the calendar.</em>
          </h1>
          <p className="intro">
            Upcoming sessions, past visits, and anything you cancelled.
          </p>
        </div>
        <Link className="button" to="/sessions" viewTransition>
          Book a session <ArrowUpRightIcon />
        </Link>
      </section>
      <div className="tab-bar" role="group" aria-label="Appointment filter">
        <button
          className={tab === "upcoming" ? "selected" : ""}
          aria-pressed={tab === "upcoming"}
          onClick={() => setTab("upcoming")}
        >
          Upcoming <span>{upcoming.length}</span>
        </button>
        <button
          className={tab === "history" ? "selected" : ""}
          aria-pressed={tab === "history"}
          onClick={() => setTab("history")}
        >
          Past & cancelled <span>{history.length}</span>
        </button>
      </div>
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {!cancel && <ErrorNotice message={error} />}
      {resource.loading && !resource.data ? (
        <AppointmentListSkeleton />
      ) : (tab === "upcoming" ? upcoming : history).length ? (
        tab === "upcoming" ? (
          groups.map((group) => (
            <section
              className="appointment-group"
              key={group.title}
              aria-label={group.title}
            >
              <h2 className="group-title">
                {group.title}{" "}
                <span className="count">{group.items.length}</span>
              </h2>
              <AppointmentRows
                items={group.items}
                onCancel={(a) => {
                  setError("");
                  setCancel(a);
                }}
              />
            </section>
          ))
        ) : (
          <AppointmentRows items={history} />
        )
      ) : (
        !resource.error && (
          <Empty
            icon={<CalendarIcon />}
            title={
              tab === "upcoming"
                ? "A little room for something new."
                : "Your story starts here."
            }
          >
            <p>
              {tab === "upcoming"
                ? "Nothing booked yet. Pick a time that suits you, or let the assistant find one."
                : "Your completed and cancelled sessions will appear here."}
            </p>
            <div className="actions empty-actions">
              <Link className="button" to="/sessions" viewTransition>
                Explore sessions <ArrowUpRightIcon />
              </Link>
              {tab === "upcoming" && (
                <Link
                  className="button secondary"
                  to="/assistant"
                  viewTransition
                >
                  Ask the assistant <SparkleIcon />
                </Link>
              )}
            </div>
          </Empty>
        )
      )}
      {cancel && (
        <ConfirmDialog
          title="Cancel this session?"
          busy={busy}
          onConfirm={confirmCancel}
          onClose={() => setCancel(null)}
          label="Cancel session"
        >
          <p>
            {cancel.serviceName} with {cancel.providerName}
            <br />
            {dateTime(cancel.startTime)}
          </p>
          <p className="muted">
            Your appointment stays in your history. The time becomes available
            for someone else.
          </p>
          <ErrorNotice message={error} />
        </ConfirmDialog>
      )}
    </>
  );
}
