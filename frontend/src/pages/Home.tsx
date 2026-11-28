import { Link } from "react-router-dom";
import { useAuth } from "../lib/auth";
import { useResource } from "../lib/useResource";
import type { Appointment, Catalog, SlotPage } from "../lib/types";
import {
  dateParts,
  downloadCalendarEvent,
  ErrorNotice,
  startsIn,
  utc,
} from "../components/ui";
import { Avatar } from "../components/Avatar";
import {
  ArrowRightIcon,
  ArrowUpRightIcon,
  BriefcaseIcon,
  CalendarIcon,
  SearchIcon,
  SparkleIcon,
} from "../components/icons";

/** Booked appointments that have not started yet, soonest first. */
function upcoming(items: Appointment[] | undefined) {
  const now = Date.now();
  return (items ?? [])
    .filter((a) => a.status === "BOOKED" && utc(a.startTime).getTime() > now)
    .sort((a, b) => utc(a.startTime).getTime() - utc(b.startTime).getTime());
}

export function Home() {
  const { account } = useAuth();
  return (
    <>
      {account?.role === "CUSTOMER" ? (
        <CustomerWelcome name={account.name} />
      ) : account?.role === "PROVIDER" ? (
        <TutorWelcome name={account.name} />
      ) : (
        <VisitorHero />
      )}
      <MeetTheTutors />
      {!account && <HowItWorks />}
    </>
  );
}

function VisitorHero() {
  const { assistantAvailable } = useAuth();
  const slots = useResource<SlotPage>("/api/slots?size=1");
  const slot = slots.data?.items[0];
  const date = slot && dateParts(slot.startTime);
  return (
    <section className="home-hero">
      <div className="hero-copy">
        <p className="eyebrow">
          <span className="live-dot" /> A LITTLE SUPPORT. A BIG DIFFERENCE.
        </p>
        <h1>
          Your next
          <br />
          breakthrough
          <br />
          <em>starts here.</em>
        </h1>
        <p className="intro">
          A tricky equation. An unfinished essay. Whatever’s next, find someone
          who can help you move forward.
        </p>
        <div className="actions">
          <Link to="/sessions" className="button" viewTransition>
            Find your session <ArrowUpRightIcon />
          </Link>
          {assistantAvailable && (
            <Link to="/assistant" className="text-link" viewTransition>
              Meet your AI assistant <SparkleIcon />
            </Link>
          )}
        </div>
        <p className="hero-note">
          One-on-one tutoring. Time set aside for you.
        </p>
      </div>
      <div className="hero-board">
        <div className="board-heading">
          <span>MAKE ROOM FOR PROGRESS</span>
          <ArrowUpRightIcon />
        </div>
        <div className="board-title">
          Good questions.
          <br />
          <em>Great company.</em>
        </div>
        <div className="board-orbit" aria-hidden="true">
          <span>+</span>
          <span>∑</span>
          <span>“a”</span>
        </div>
        <div className="spotlight">
          <p className="eyebrow">NEXT AVAILABLE SESSION</p>
          {slot && date ? (
            <>
              <div className="spotlight-date">
                <b>{date.day}</b>
                <span>
                  {date.month}
                  <br />
                  {date.time}
                </span>
              </div>
              <h3>{slot.serviceName}</h3>
              <p>
                with {slot.providerName} · {slot.durationMinutes} min
              </p>
              <Link
                to={`/book/${slot.slotId}`}
                viewTransition
                className="round-link"
                aria-label={`View ${slot.serviceName}`}
              >
                <ArrowUpRightIcon />
              </Link>
            </>
          ) : (
            <p>
              {slots.loading
                ? "Finding your next opportunity…"
                : "Explore the schedule for your next session."}
            </p>
          )}
        </div>
      </div>
    </section>
  );
}

/** The next appointment as a card: when, with whom, countdown, actions. */
function NextSession({
  appointment,
  withName,
  detailsHref,
}: {
  appointment: Appointment;
  withName: string;
  detailsHref?: string;
}) {
  const day = dateParts(appointment.startTime);
  const countdown = startsIn(appointment.startTime);
  return (
    <>
      <div className="next-when">
        <div className="date-tile">
          <span>{day.month}</span>
          <b>{day.day}</b>
        </div>
        <div>
          <strong>{day.weekday}</strong>
          <span>{day.time}</span>
        </div>
        {countdown && <span className="countdown">{countdown}</span>}
      </div>
      <h2>{appointment.serviceName}</h2>
      <div className="next-with">
        <Avatar name={withName} />
        <span>with {withName}</span>
      </div>
      <div className="actions">
        {detailsHref && (
          <Link className="button small" to={detailsHref} viewTransition>
            View details <ArrowUpRightIcon />
          </Link>
        )}
        <button
          className="secondary small"
          onClick={() =>
            downloadCalendarEvent({
              id: appointment.appointmentId,
              title: `${appointment.serviceName} with ${withName}`,
              start: appointment.startTime,
              end: appointment.endTime,
            })
          }
        >
          <CalendarIcon /> Add to calendar
        </button>
      </div>
    </>
  );
}

function CustomerWelcome({ name }: { name: string }) {
  const { assistantAvailable } = useAuth();
  const appointments = useResource<Appointment[]>("/api/customer/appointments");
  const next = upcoming(appointments.data);
  return (
    <section className="welcome">
      <div className="welcome-copy">
        <p className="eyebrow">WELCOME BACK</p>
        <h1>
          Hi {name.split(" ")[0]}, <em>ready for the next step?</em>
        </h1>
        <nav className="quick-actions" aria-label="Quick actions">
          <Link to="/sessions" className="quick-action" viewTransition>
            <SearchIcon />
            <span>
              <strong>Find a session</strong>
              <small>Browse open times by subject or tutor</small>
            </span>
          </Link>
          <Link to="/appointments" className="quick-action" viewTransition>
            <CalendarIcon />
            <span>
              <strong>My appointments</strong>
              <small>
                {appointments.data
                  ? `${next.length} upcoming`
                  : "Your sessions in one place"}
              </small>
            </span>
          </Link>
          {assistantAvailable && (
            <Link to="/assistant" className="quick-action" viewTransition>
              <SparkleIcon />
              <span>
                <strong>Ask the assistant</strong>
                <small>Find a time or check a policy</small>
              </span>
            </Link>
          )}
        </nav>
      </div>
      <aside className="next-session panel" aria-label="Your next session">
        <p className="eyebrow">YOUR NEXT SESSION</p>
        <ErrorNotice message={appointments.error} retry={appointments.reload} />
        {appointments.loading ? (
          <div className="skeleton-stack" role="status" aria-label="Loading">
            <span className="skeleton" style={{ width: "40%", height: 56 }} />
            <span className="skeleton" style={{ width: "70%", height: 28 }} />
            <span className="skeleton" style={{ width: "50%", height: 14 }} />
          </div>
        ) : next[0] ? (
          <NextSession
            appointment={next[0]}
            withName={next[0].providerName}
            detailsHref={`/appointments/${next[0].appointmentId}`}
          />
        ) : (
          !appointments.error && (
            <div className="next-empty">
              <h2>Nothing booked yet.</h2>
              <p className="muted">
                Pick a time that suits you; it will show up here.
              </p>
              <Link className="button small" to="/sessions" viewTransition>
                Find a session <ArrowUpRightIcon />
              </Link>
            </div>
          )
        )}
      </aside>
    </section>
  );
}

function TutorWelcome({ name }: { name: string }) {
  const appointments = useResource<Appointment[]>("/api/provider/appointments");
  const next = upcoming(appointments.data);
  return (
    <section className="welcome">
      <div className="welcome-copy">
        <p className="eyebrow">WELCOME BACK</p>
        <h1>
          Hi {name.split(" ")[0]}, <em>your students are on the way.</em>
        </h1>
        <nav className="quick-actions" aria-label="Quick actions">
          <Link to="/provider" className="quick-action" viewTransition>
            <BriefcaseIcon />
            <span>
              <strong>Tutor workspace</strong>
              <small>
                {appointments.data
                  ? `${next.length} upcoming with students`
                  : "Availability and bookings"}
              </small>
            </span>
          </Link>
          <Link to="/sessions" className="quick-action" viewTransition>
            <SearchIcon />
            <span>
              <strong>Public schedule</strong>
              <small>See your open times as students do</small>
            </span>
          </Link>
        </nav>
      </div>
      <aside className="next-session panel" aria-label="Your next session">
        <p className="eyebrow">NEXT STUDENT SESSION</p>
        <ErrorNotice message={appointments.error} retry={appointments.reload} />
        {appointments.loading ? (
          <div className="skeleton-stack" role="status" aria-label="Loading">
            <span className="skeleton" style={{ width: "40%", height: 56 }} />
            <span className="skeleton" style={{ width: "70%", height: 28 }} />
          </div>
        ) : next[0] ? (
          <NextSession appointment={next[0]} withName={next[0].customerName} />
        ) : (
          !appointments.error && (
            <div className="next-empty">
              <h2>No bookings yet.</h2>
              <p className="muted">
                Publish a few times and students can start booking.
              </p>
              <Link className="button small" to="/provider" viewTransition>
                Add availability <ArrowUpRightIcon />
              </Link>
            </div>
          )
        )}
      </aside>
    </section>
  );
}

function MeetTheTutors() {
  const catalog = useResource<Catalog>("/api/catalog");
  const info = useResource<{ openSlotCount: number }>("/api/home");
  const providers = catalog.data?.providers ?? [];
  return (
    <section className="tutors-section" aria-labelledby="tutors-title">
      <div className="section-head">
        <div>
          <p className="eyebrow">MEET THE TUTORS</p>
          <h2 id="tutors-title">
            Good company, <em>for every subject.</em>
          </h2>
        </div>
        {info.data && (
          <Link className="text-link" to="/sessions" viewTransition>
            {info.data.openSlotCount} open{" "}
            {info.data.openSlotCount === 1 ? "session" : "sessions"}{" "}
            <ArrowRightIcon />
          </Link>
        )}
      </div>
      <ErrorNotice message={catalog.error} retry={catalog.reload} />
      <div className="tutor-grid">
        {catalog.loading
          ? [0, 1].map((i) => (
              <div
                className="tutor-card skeleton-stack"
                key={i}
                aria-hidden="true"
              >
                <span
                  className="skeleton skeleton-circle"
                  style={{ width: 52, height: 52 }}
                />
                <span
                  className="skeleton"
                  style={{ width: "50%", height: 22 }}
                />
                <span
                  className="skeleton"
                  style={{ width: "80%", height: 14 }}
                />
              </div>
            ))
          : providers.map((p) => {
              const subjects =
                catalog.data?.services.filter(
                  (s) => s.providerId === p.providerId,
                ) ?? [];
              return (
                <article className="tutor-card" key={p.providerId}>
                  <Avatar name={p.name} size="lg" />
                  <h3>
                    <Link
                      className="card-link"
                      to={`/sessions?providerId=${p.providerId}`}
                      viewTransition
                    >
                      {p.name}
                      <span className="sr-only">, see open times</span>
                    </Link>
                  </h3>
                  {p.bio && <p className="tutor-bio">{p.bio}</p>}
                  {subjects.length > 0 && (
                    <ul className="tutor-subjects" aria-label="Subjects">
                      {subjects.map((s) => (
                        <li key={s.serviceId}>
                          {s.name} · {s.durationMinutes} min
                        </li>
                      ))}
                    </ul>
                  )}
                  <span className="tutor-more" aria-hidden="true">
                    See open times <ArrowRightIcon />
                  </span>
                </article>
              );
            })}
      </div>
    </section>
  );
}

function HowItWorks() {
  return (
    <section className="home-bottom">
      <div>
        <p className="eyebrow">FROM “I’M STUCK” TO “I GET IT”</p>
        <h2>
          Small steps.
          <br /> <em>Lasting confidence.</em>
        </h2>
      </div>
      <div className="learning-steps">
        <article>
          <span>01 / FIND YOUR FIT</span>
          <h3>Start with what you need.</h3>
          <p>
            Browse subjects, tutors, and available times to find the right
            session.
          </p>
        </article>
        <article>
          <span>02 / MAKE IT HAPPEN</span>
          <h3>A place on your calendar.</h3>
          <p>
            Review the details and confirm your booking. Your appointments stay
            in one place.
          </p>
        </article>
        <article>
          <span>03 / ASK AWAY</span>
          <h3>Help, before the session.</h3>
          <p>
            Ask the assistant to find availability or explain a policy. You
            approve every booking change.
          </p>
        </article>
      </div>
    </section>
  );
}
