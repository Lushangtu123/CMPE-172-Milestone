import { Link, useSearchParams } from "react-router-dom";
import { useResource } from "../lib/useResource";
import { useAuth } from "../lib/auth";
import type { Catalog, SlotPage } from "../lib/types";
import { dateParts, Empty, ErrorNotice } from "../components/ui";
import { SessionGridSkeleton } from "../components/skeletons";
import {
  ArrowLeftIcon,
  ArrowRightIcon,
  ArrowUpRightIcon,
  SearchIcon,
} from "../components/icons";

const FILTERS = ["providerId", "serviceId", "date"] as const;

/** YYYY-MM-DD for the visitor's own calendar day, `offset` days from today. */
function localDay(offset = 0) {
  const d = new Date();
  d.setDate(d.getDate() + offset);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/**
 * The page URL keeps a readable local `date`; the API gets that day as an instant range
 * [local midnight, next local midnight), so "Today" means the visitor's today.
 */
function apiQuery(params: URLSearchParams) {
  const query = new URLSearchParams(params);
  const date = query.get("date");
  if (date) {
    const [y, m, d] = date.split("-").map(Number);
    query.delete("date");
    query.set("from", new Date(y, m - 1, d).toISOString());
    query.set("to", new Date(y, m - 1, d + 1).toISOString());
  }
  return query.toString();
}

export function Sessions() {
  const [params, setParams] = useSearchParams();
  const { account } = useAuth();
  const catalog = useResource<Catalog>("/api/catalog");
  const slots = useResource<SlotPage>("/api/slots?" + apiQuery(params), {
    keepPrevious: true,
  });

  const providerId = params.get("providerId") ?? "";
  const serviceId = params.get("serviceId") ?? "";
  const date = params.get("date") ?? "";
  const filtered = FILTERS.some((key) => params.get(key));
  const today = localDay();
  const tomorrow = localDay(1);

  const services = (catalog.data?.services ?? []).filter(
    (s) => !providerId || String(s.providerId) === providerId,
  );
  const nameCount = new Map<string, number>();
  for (const s of services)
    nameCount.set(s.name, (nameCount.get(s.name) ?? 0) + 1);

  /** Apply filter changes immediately; any filter change returns to page one. */
  function update(changes: Partial<Record<(typeof FILTERS)[number], string>>) {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value);
      else next.delete(key);
    }
    next.delete("page");
    setParams(next, { replace: true });
  }
  function chooseProvider(value: string) {
    const keepService = catalog.data?.services.some(
      (s) =>
        String(s.serviceId) === serviceId && String(s.providerId) === value,
    );
    update({ providerId: value, serviceId: keepService ? serviceId : "" });
  }
  function page(value: number) {
    const next = new URLSearchParams(params);
    next.set("page", String(value));
    setParams(next);
  }

  return (
    <>
      <section className="page-heading">
        <div>
          <h1>
            Find your <em>next session.</em>
          </h1>
          <p className="intro">
            Bring your questions. We’ll make room for the answers.
          </p>
        </div>
      </section>

      <section className="filters panel" aria-label="Filter sessions">
        <div className="filter-row">
          <div className="filter-field filter-tutor">
            <label htmlFor="provider">Tutor</label>
            <select
              id="provider"
              value={providerId}
              onChange={(e) => chooseProvider(e.target.value)}
            >
              <option value="">All tutors</option>
              {catalog.data?.providers.map((p) => (
                <option key={p.providerId} value={p.providerId}>
                  {p.name}
                </option>
              ))}
            </select>
          </div>
          <div className="filter-field">
            <span className="filter-label" id="day-label">
              Day
            </span>
            <div className="chip-row" role="group" aria-labelledby="day-label">
              <button
                type="button"
                className="chip"
                aria-pressed={!date}
                onClick={() => update({ date: "" })}
              >
                Any day
              </button>
              <button
                type="button"
                className="chip"
                aria-pressed={date === today}
                onClick={() => update({ date: today })}
              >
                Today
              </button>
              <button
                type="button"
                className="chip"
                aria-pressed={date === tomorrow}
                onClick={() => update({ date: tomorrow })}
              >
                Tomorrow
              </button>
              <input
                type="date"
                className={
                  "chip-date" +
                  (date && date !== today && date !== tomorrow
                    ? " is-active"
                    : "")
                }
                aria-label="Pick a date"
                value={date}
                onChange={(e) => update({ date: e.target.value })}
              />
            </div>
          </div>
        </div>
        <div className="filter-field">
          <span className="filter-label" id="subject-label">
            Subject
          </span>
          <div
            className="chip-row"
            role="group"
            aria-labelledby="subject-label"
          >
            <button
              type="button"
              className="chip"
              aria-pressed={!serviceId}
              onClick={() => update({ serviceId: "" })}
            >
              All subjects
            </button>
            {services.map((s) => (
              <button
                type="button"
                className="chip"
                key={s.serviceId}
                aria-pressed={String(s.serviceId) === serviceId}
                onClick={() => update({ serviceId: String(s.serviceId) })}
              >
                {s.name}
                {(nameCount.get(s.name) ?? 0) > 1 && (
                  <span className="chip-note"> · {s.providerName}</span>
                )}
              </button>
            ))}
          </div>
        </div>
      </section>

      <ErrorNotice message={catalog.error} retry={catalog.reload} />
      <ErrorNotice message={slots.error} retry={slots.reload} />
      <div className="section-caption">
        <h2>
          Available sessions{" "}
          <span className="count">{slots.data?.total ?? "—"}</span>
        </h2>
        {filtered ? (
          <button
            type="button"
            className="text-button"
            onClick={() => setParams({}, { replace: true })}
          >
            Clear filters
          </button>
        ) : (
          <span>TIMES IN YOUR TIME ZONE</span>
        )}
      </div>
      {slots.loading && !slots.data ? (
        <SessionGridSkeleton />
      ) : slots.data?.items.length ? (
        <div
          className={"session-grid" + (slots.loading ? " is-refreshing" : "")}
          aria-busy={slots.loading}
        >
          {slots.data.items.map((slot) => {
            const day = dateParts(slot.startTime);
            const canBook = account?.role !== "PROVIDER";
            return (
              <article
                className={"session-card" + (canBook ? " is-linked" : "")}
                key={slot.slotId}
              >
                <div className="session-top">
                  <span className="subject-label">
                    {slot.durationMinutes} MIN · ONE-ON-ONE
                  </span>
                  <span className="open-dot">Available</span>
                </div>
                <h3>
                  {canBook ? (
                    <Link
                      className="card-link"
                      to={`/book/${slot.slotId}`}
                      viewTransition
                    >
                      {slot.serviceName}
                      <span className="sr-only">
                        , {day.weekday} {day.month} {day.day}, {day.time}
                      </span>
                    </Link>
                  ) : (
                    slot.serviceName
                  )}
                </h3>
                <p className="muted">{slot.description}</p>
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
                <div className="session-bottom">
                  <div className="date-tile">
                    <span>{day.month}</span>
                    <b>{day.day}</b>
                  </div>
                  <div className="slot-time">
                    <strong>{day.weekday}</strong>
                    <span>{day.time}</span>
                  </div>
                  {canBook && (
                    <span className="round-arrow" aria-hidden="true">
                      <ArrowUpRightIcon />
                    </span>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      ) : (
        !slots.error &&
        !slots.loading && (
          <Empty title="Let’s try another time." icon={<SearchIcon />}>
            <p>
              No sessions match these filters. Try another tutor, subject, or
              day.
            </p>
            <button className="secondary" onClick={() => setParams({})}>
              See all sessions
            </button>
          </Empty>
        )
      )}
      {slots.data && slots.data.total > slots.data.size && (
        <nav className="pagination" aria-label="Session pages">
          <button
            className="secondary"
            disabled={slots.data.page === 0 || slots.loading}
            onClick={() => page(slots.data!.page - 1)}
          >
            <ArrowLeftIcon /> Previous
          </button>
          <span>
            Page {slots.data.page + 1} of{" "}
            {Math.ceil(slots.data.total / slots.data.size)}
          </span>
          <button
            className="secondary"
            disabled={
              (slots.data.page + 1) * slots.data.size >= slots.data.total ||
              slots.loading
            }
            onClick={() => page(slots.data!.page + 1)}
          >
            Next <ArrowRightIcon />
          </button>
        </nav>
      )}
    </>
  );
}
