/** Initials in a colored circle; the color is stable per name, so a tutor looks the same everywhere. */
const TONES = 6;

function tone(name: string) {
  let hash = 0;
  for (const char of name) hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  return (hash % TONES) + 1;
}

export function initials(name: string) {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]!.toUpperCase())
    .join("");
}

export function Avatar({
  name,
  size = "md",
}: {
  name: string;
  size?: "sm" | "md" | "lg";
}) {
  return (
    <span className={`avatar tone-${tone(name)} ${size}`} aria-hidden="true">
      {initials(name)}
    </span>
  );
}
