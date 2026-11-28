import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../lib/api";
import { useResource } from "../lib/useResource";
import type { Appointment, Slot } from "../lib/types";
import {
  Badge,
  dateParts,
  dateTime,
  ErrorNotice,
  Loading,
} from "../components/ui";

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
      navigate(`/appointments/${result.appointmentId}`, { replace: true });
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  const slot = resource.data;
  const day = slot && dateParts(slot.startTime);
  const started =
    slot && new Date(slot.startTime + "Z").getTime() <= Date.now();
  return (
    <>
      <Link className="back-link" to="/sessions">
        ← Back to sessions
      </Link>
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {resource.loading && <Loading />}
      {slot && day && (
        <section className="booking-layout">
          <div className="booking-main">
            <p className="eyebrow">BOOK A SESSION</p>
            <h1>{slot.serviceName}</h1>
            {slot.description && <p className="intro">{slot.description}</p>}
            <div className="tutor-line">
              <span className="avatar">
                {slot.providerName
                  .split(" ")
                  .map((n) => n[0])
                  .join("")}
              </span>
              <div>
                <strong>{slot.providerName}</strong>
                <span>Your tutor</span>
              </div>
            </div>
          </div>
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
              <li>All times are shown in UTC.</li>
            </ul>
          </section>
          <aside className="panel booking-summary" aria-label="Booking summary">
            <p className="eyebrow">YOUR SESSION</p>
            <div className="summary-when">
              <div className="date-tile">
                <span>{day.month}</span>
                <b>{day.day}</b>
              </div>
              <div>
                <strong>{day.weekday}</strong>
                <span>{day.time} UTC</span>
              </div>
            </div>
            <dl className="details-list">
              <div>
                <dt>Tutor</dt>
                <dd>{slot.providerName}</dd>
              </div>
              <div>
                <dt>Starts</dt>
                <dd>{dateTime(slot.startTime)} UTC</dd>
              </div>
              <div>
                <dt>Ends</dt>
                <dd>{dateTime(slot.endTime)} UTC</dd>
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
              {busy
                ? "Reserving your session…"
                : slot.status === "OPEN" && !started
                  ? "Confirm booking ↗"
                  : "Session unavailable"}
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
export function Confirmation() {
  const { id } = useParams();
  const resource = useResource<Appointment>(`/api/customer/appointments/${id}`);
  return (
    <div className="confirmation panel">
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {resource.loading && <Loading />}
      {resource.data && (
        <>
          <span className="success-seal" aria-hidden="true">
            ✓
          </span>
          <p className="eyebrow">APPOINTMENT #{resource.data.appointmentId}</p>
          <h1>
            {resource.data.status === "BOOKED" ? (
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
          <Badge>{resource.data.status}</Badge>
          <h2>{resource.data.serviceName}</h2>
          <p>with {resource.data.providerName}</p>
          <p className="confirmation-time">
            {dateTime(resource.data.startTime)} UTC
          </p>
          <div className="actions">
            <Link className="button" to="/appointments">
              My appointments ↗
            </Link>
            <Link className="secondary button" to="/assistant">
              Ask the assistant ✦
            </Link>
          </div>
        </>
      )}
    </div>
  );
}
