import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { useTheme, type ThemeMode } from "../lib/theme";
import { CheckIcon, MonitorIcon, MoonIcon, SunIcon } from "./icons";

const OPTIONS: {
  mode: ThemeMode;
  label: string;
  Icon: () => React.JSX.Element;
}[] = [
  { mode: "system", label: "System", Icon: MonitorIcon },
  { mode: "light", label: "Light", Icon: SunIcon },
  { mode: "dark", label: "Dark", Icon: MoonIcon },
];

/** Theme picker: follow the OS, or force light or dark. */
export function ThemeMenu() {
  const { theme, mode, setMode } = useTheme();
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const items = useRef<(HTMLButtonElement | null)[]>([]);

  useEffect(() => {
    if (!open) return;
    items.current[OPTIONS.findIndex((o) => o.mode === mode)]?.focus();
    const outside = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", outside);
    return () => document.removeEventListener("pointerdown", outside);
  }, [open, mode]);

  function close() {
    setOpen(false);
    button.current?.focus();
  }
  function onMenuKey(e: KeyboardEvent<HTMLDivElement>) {
    const index = items.current.indexOf(
      document.activeElement as HTMLButtonElement,
    );
    if (e.key === "Escape") close();
    else if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      e.preventDefault();
      const step = e.key === "ArrowDown" ? 1 : -1;
      items.current[(index + step + OPTIONS.length) % OPTIONS.length]?.focus();
    } else if (e.key === "Tab") setOpen(false);
  }

  const current = OPTIONS.find((o) => o.mode === mode)!;
  const ButtonIcon =
    mode === "system" ? MonitorIcon : theme === "dark" ? MoonIcon : SunIcon;
  return (
    <div className="theme-menu" ref={root}>
      <button
        ref={button}
        type="button"
        className="icon-button theme-toggle"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={`Theme: ${current.label}`}
        title={`Theme: ${current.label}`}
        onClick={() => setOpen((v) => !v)}
      >
        <ButtonIcon />
      </button>
      {open && (
        <div
          className="theme-options"
          role="menu"
          aria-label="Theme"
          onKeyDown={onMenuKey}
        >
          {OPTIONS.map(({ mode: option, label, Icon }, i) => (
            <button
              key={option}
              ref={(el) => {
                items.current[i] = el;
              }}
              type="button"
              role="menuitemradio"
              aria-checked={mode === option}
              onClick={() => {
                setMode(option);
                close();
              }}
            >
              <Icon />
              {label}
              {mode === option && (
                <span className="theme-check" aria-hidden="true">
                  <CheckIcon />
                </span>
              )}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
