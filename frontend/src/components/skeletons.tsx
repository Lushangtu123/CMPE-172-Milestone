/** Placeholders shaped like the content they stand in for, shown while it loads. */
function Bar({ w, h = 12 }: { w: string; h?: number }) {
  return <span className="skeleton" style={{ width: w, height: h }} />;
}

export function SessionGridSkeleton({ count = 3 }: { count?: number }) {
  return (
    <div className="session-grid" role="status" aria-label="Loading sessions">
      {Array.from({ length: count }, (_, i) => (
        <div className="session-card skeleton-card" key={i} aria-hidden="true">
          <div className="session-top">
            <Bar w="40%" h={10} />
            <Bar w="18%" h={10} />
          </div>
          <Bar w="72%" h={30} />
          <Bar w="88%" />
          <div className="tutor-line">
            <span className="skeleton skeleton-circle" />
            <Bar w="35%" />
          </div>
          <div className="session-bottom">
            <span className="skeleton skeleton-tile" />
            <Bar w="30%" />
            <span className="skeleton skeleton-circle skeleton-round" />
          </div>
        </div>
      ))}
    </div>
  );
}

export function AppointmentListSkeleton({ rows = 2 }: { rows?: number }) {
  return (
    <div role="status" aria-label="Loading appointments">
      {Array.from({ length: rows }, (_, i) => (
        <div className="appointment-row" key={i} aria-hidden="true">
          <span className="skeleton skeleton-tile" />
          <div className="appointment-info skeleton-stack">
            <Bar w="18%" h={9} />
            <Bar w="45%" h={24} />
            <Bar w="35%" />
          </div>
          <Bar w="70px" h={24} />
        </div>
      ))}
    </div>
  );
}

export function ListSkeleton({ rows = 3 }: { rows?: number }) {
  return (
    <div role="status" aria-label="Loading">
      {Array.from({ length: rows }, (_, i) => (
        <div className="skeleton-line-row" key={i} aria-hidden="true">
          <Bar w="40%" h={14} />
          <Bar w="25%" />
        </div>
      ))}
    </div>
  );
}

export function BookingSkeleton() {
  return (
    <section
      className="booking-layout"
      role="status"
      aria-label="Loading session"
    >
      <div className="booking-main skeleton-stack" aria-hidden="true">
        <Bar w="22%" h={10} />
        <Bar w="65%" h={46} />
        <Bar w="50%" h={16} />
      </div>
      <div className="panel booking-summary skeleton-stack" aria-hidden="true">
        <Bar w="30%" h={10} />
        <Bar w="60%" h={40} />
        <Bar w="100%" />
        <Bar w="100%" />
        <Bar w="100%" h={48} />
      </div>
    </section>
  );
}
