import { useState } from "react";
import { Avatar } from "../components/Avatar";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../lib/api";
import { useResource } from "../lib/useResource";
import type { Appointment, Slot, SlotPage } from "../lib/types";
import {
  Badge,
  dateParts,
  dateTime,
  downloadCalendarEvent,
  ErrorNotice,
  Loading,
  localZone,
  startsIn,
  utc,
} from "../components/ui";
import { BookingSkeleton } from "../components/skeletons";
import {
  ArrowLeftIcon,
  ArrowRightIcon,
  ArrowUpRightIcon,
  CalendarIcon,
  CheckIcon,
  SparkleIcon,
} from "../components/icons";

export function Booking() {
  const { id } = useParams();
  const resource = useResource<Slot>(`/api/slots/${id}`);
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function book() {
    if (!resource.data) return;
    setBusy(true);
    setError("");
    try {
      const result = await api<{ appointmentId: number }>(
        "/api/customer/appointments",
        {
          data: {
            slotId: resource.data.slotId,
            serviceId: resource.data.serviceId,
          },
        },
      );
      navigate(`/appointments/${result.appointmentId}`, {
        replace: true,
        viewTransition: true,
      });
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  const slot = resource.data;
  const day = slot && dateParts(slot.startTime);
  const started = slot && utc(slot.startTime).getTime() <= Date.now();
  return (
    <>
      <Link className="back-link" to="/sessions" viewTransition>
        <ArrowLeftIcon /> Back to sessions
      </Link>
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {resource.loading && <BookingSkeleton />}
      {slot && day && (
        <section className="booking-layout">
          <div className="booking-main">
            <p className="eyebrow">BOOK A SESSION</p>
            <h1>{slot.serviceName}</h1>
            {slot.description && <p className="intro">{slot.description}</p>}
            <div className="tutor-line">
              <Avatar name={slot.providerName} />
              <div>
                <strong>{slot.providerName}</strong>
                <span>{slot.providerBio || "Your tutor"}</span>
              </div>
            </div>
          </div>
          <div className="booking-notes">
            <section className="good-to-know" aria-labelledby="know-title">
              <h2 id="know-title">Good to know</h2>
              <ul>
                <li>
                  One-on-one with {slot.providerName.split(" ")[0]} for{" "}
                  {slot.durationMinutes} minutes.
                </li>
                <li>Your spot is reserved once the confirmation appears.</li>
                <li>
                  Plans change? Cancel from My appointments any time before the
                  session starts.
                </li>
                <li>Times are shown in your time zone ({localZone()}).</li>
              </ul>
            </section>
            <OtherTimes slot={slot} />
          </div>
          <aside className="panel booking-summary" aria-label="Booking summary">
            <p className="eyebrow">YOUR SESSION</p>
            <div className="summary-when">
              <div className="date-tile">
                <span>{day.month}</span>
                <b>{day.day}</b>
              </div>
              <div>
                <strong>{day.weekday}</strong>
                <span>{day.time}</span>
              </div>
            </div>
            <dl className="details-list">
              <div>
                <dt>Tutor</dt>
                <dd>{slot.providerName}</dd>
              </div>
              <div>
                <dt>Starts</dt>
                <dd>{dateTime(slot.startTime)}</dd>
              </div>
              <div>
                <dt>Ends</dt>
                <dd>{dateTime(slot.endTime)}</dd>
              </div>
              <div>
                <dt>Duration</dt>
                <dd>{slot.durationMinutes} minutes</dd>
              </div>
            </dl>
            <ErrorNotice message={error} />
            <button
              className="full"
              disabled={busy || slot.status !== "OPEN" || Boolean(started)}
              onClick={book}
            >
              {busy ? (
                "Reserving your session…"
              ) : slot.status === "OPEN" && !started ? (
                <>
                  Confirm booking <ArrowUpRightIcon />
                </>
              ) : (
                "Session unavailable"
              )}
            </button>
            <Link to="/sessions" className="cancel-link">
              Choose another session
            </Link>
          </aside>
        </section>
      )}
    </>
  );
}
/** A few more open times with the same tutor, for a quick switch. */
function OtherTimes({ slot }: { slot: Slot }) {
  const others = useResource<SlotPage>(
    `/api/slots?providerId=${slot.providerId}&size=5`,
  );
  const items = (others.data?.items ?? [])
    .filter((s) => s.slotId !== slot.slotId)
    .slice(0, 4);
  if (!others.loading && items.length === 0) return null;
  return (
    <section className="other-times" aria-labelledby="other-times-title">
      <h2 id="other-times-title">
        Other times with {slot.providerName.split(" ")[0]}
      </h2>
      {others.loading ? (
        <div className="skeleton-stack" role="status" aria-label="Loading">
          <span className="skeleton" style={{ height: 58 }} />
          <span className="skeleton" style={{ height: 58 }} />
        </div>
      ) : (
        <ul>
          {items.map((s) => {
            const d = dateParts(s.startTime);
            return (
              <li key={s.slotId}>
                <Link
                  className="other-time"
                  to={`/book/${s.slotId}`}
                  viewTransition
                >
                  <span className="date-tile">
                    <span>{d.month}</span>
                    <b>{d.day}</b>
                  </span>
                  <span className="other-time-text">
                    <strong>
                      {d.weekday}, {d.time}
                    </strong>
                    <small>
                      {s.serviceName} · {s.durationMinutes} min
                    </small>
                  </span>
                  <ArrowRightIcon />
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

export function Confirmation() {
  const { id } = useParams();
  const resource = useResource<Appointment>(`/api/customer/appointments/${id}`);
  const appointment = resource.data;
  const countdown =
    appointment?.status === "BOOKED" ? startsIn(appointment.startTime) : null;
  return (
    <div className="confirmation panel">
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {resource.loading && <Loading />}
      {appointment && (
        <>
          <span className="success-seal" aria-hidden="true">
            <CheckIcon />
          </span>
          <p className="eyebrow">APPOINTMENT #{appointment.appointmentId}</p>
          <h1>
            {appointment.status === "BOOKED" ? (
              <>
                You’re
                <br />
                <em>all booked.</em>
              </>
            ) : (
              <>
                Your session
                <br />
                <em>details.</em>
              </>
            )}
          </h1>
          <Badge>{appointment.status}</Badge>
          <h2>{appointment.serviceName}</h2>
          <p>with {appointment.providerName}</p>
          <div className="confirmation-time">
            <span>{dateTime(appointment.startTime)}</span>
            {countdown && <span className="countdown">{countdown}</span>}
          </div>
          <div className="actions">
            <Link className="button" to="/appointments" viewTransition>
              My appointments <ArrowUpRightIcon />
            </Link>
            {countdown && (
              <button
                className="secondary"
                onClick={() =>
                  downloadCalendarEvent({
                    id: appointment.appointmentId,
                    title: `${appointment.serviceName} with ${appointment.providerName}`,
                    start: appointment.startTime,
                    end: appointment.endTime,
                  })
                }
              >
                <CalendarIcon /> Add to calendar
              </button>
            )}
          </div>
          <p className="confirmation-next">
            Questions before the session?{" "}
            <Link className="text-link" to="/assistant" viewTransition>
              Ask the assistant <SparkleIcon />
            </Link>
          </p>
        </>
      )}
    </div>
  );
}
