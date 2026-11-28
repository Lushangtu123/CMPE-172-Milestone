import { useCallback, useEffect, useState } from "react";

export type Theme = "light" | "dark";
const KEY = "tutorconnect-theme";
const media = () => window.matchMedia("(prefers-color-scheme: dark)");

function stored(): Theme | null {
  try {
    const value = localStorage.getItem(KEY);
    return value === "light" || value === "dark" ? value : null;
  } catch {
    return null;
  }
}

/** The theme in effect: the visitor's explicit choice, else the OS setting. */
export function useTheme() {
  const [choice, setChoice] = useState<Theme | null>(stored);
  const [system, setSystem] = useState<Theme>(() =>
    media().matches ? "dark" : "light",
  );

  useEffect(() => {
    const query = media();
    const update = () => setSystem(query.matches ? "dark" : "light");
    query.addEventListener("change", update);
    return () => query.removeEventListener("change", update);
  }, []);

  const theme = choice ?? system;

  useEffect(() => {
    const root = document.documentElement;
    if (choice) root.dataset.theme = choice;
    else delete root.dataset.theme;
    for (const meta of document.querySelectorAll('meta[name="theme-color"]'))
      meta.setAttribute("content", theme === "dark" ? "#111915" : "#f7f5ee");
  }, [choice, theme]);

  /** "system" clears the override so the site follows the OS again. */
  const setMode = useCallback((mode: ThemeMode) => {
    const value = mode === "system" ? null : mode;
    try {
      if (value) localStorage.setItem(KEY, value);
      else localStorage.removeItem(KEY);
    } catch {
      /* storage unavailable: the choice lasts for this page view only */
    }
    setChoice(value);
  }, []);

  return { theme, mode: (choice ?? "system") as ThemeMode, setMode };
}

export type ThemeMode = Theme | "system";
