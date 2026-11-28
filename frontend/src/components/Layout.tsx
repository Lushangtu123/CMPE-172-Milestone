import { useEffect, useState } from "react";
import {
  Link,
  NavLink,
  Outlet,
  useLocation,
  useNavigate,
} from "react-router-dom";
import { useAuth } from "../lib/auth";
import { useTheme } from "../lib/theme";
import { ErrorNotice, localZone } from "./ui";
import { useToast } from "./toast";
import {
  ArrowUpRightIcon,
  BriefcaseIcon,
  CalendarIcon,
  HomeIcon,
  MoonIcon,
  SearchIcon,
  SparkleIcon,
  SunIcon,
} from "./icons";

function NavLabel({ full, short }: { full: string; short: string }) {
  return (
    <>
      <span className="nav-label">{full}</span>
      <span className="nav-label-short">{short}</span>
    </>
  );
}

export function Layout() {
  const { account, logout } = useAuth();
  const { theme, toggle } = useTheme();
  const toast = useToast();
  const location = useLocation();
  const navigate = useNavigate();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    window.scrollTo(0, 0);
    setError("");
  }, [location.pathname]);
  async function signOut() {
    setBusy(true);
    try {
      await logout();
      toast("You’re signed out. See you soon.");
      navigate("/sign-in", { viewTransition: true });
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <a className="skip-link" href="#main-content">
        Skip to content
      </a>
      <header className="site-header">
        <Link
          className="brand"
          to="/"
          viewTransition
          aria-label="TutorConnect home"
        >
          <span className="brand-mark">t.</span>TutorConnect
          <span className="brand-dot">®</span>
        </Link>
        <nav aria-label="Main navigation" className="main-nav">
          <NavLink viewTransition to="/" end className="nav-home">
            <HomeIcon />
            <NavLabel full="Home" short="Home" />
          </NavLink>
          <NavLink viewTransition to="/sessions">
            <SearchIcon />
            <NavLabel full="Find a session" short="Sessions" />
          </NavLink>
          {account?.role === "CUSTOMER" && (
            <>
              <NavLink viewTransition to="/appointments">
                <CalendarIcon />
                <NavLabel full="My appointments" short="Appointments" />
              </NavLink>
              <NavLink viewTransition to="/assistant">
                <SparkleIcon />
                <NavLabel full="AI assistant" short="Assistant" />
                <span className="tiny-star" aria-hidden="true">
                  <SparkleIcon />
                </span>
              </NavLink>
            </>
          )}
          {account?.role === "PROVIDER" && (
            <NavLink viewTransition to="/provider">
              <BriefcaseIcon />
              <NavLabel full="Tutor workspace" short="Workspace" />
            </NavLink>
          )}
        </nav>
        <div className="account-menu">
          <button
            type="button"
            className="icon-button theme-toggle"
            onClick={toggle}
            aria-label={
              theme === "dark"
                ? "Switch to light theme"
                : "Switch to dark theme"
            }
            title={theme === "dark" ? "Light theme" : "Dark theme"}
          >
            {theme === "dark" ? <SunIcon /> : <MoonIcon />}
          </button>
          {account ? (
            <>
              <span className="account-name">{account.name.split(" ")[0]}</span>
              <button
                className="secondary small"
                onClick={signOut}
                disabled={busy}
              >
                {busy ? "Signing out…" : "Sign out"}
              </button>
            </>
          ) : (
            <Link className="button small" to="/sign-in" viewTransition>
              Sign in <ArrowUpRightIcon />
            </Link>
          )}
        </div>
      </header>
      <main
        id="main-content"
        tabIndex={-1}
        className={
          location.pathname === "/assistant" ? "main assistant-main" : "main"
        }
      >
        <ErrorNotice message={error} />
        <Outlet />
      </main>
      {location.pathname !== "/assistant" && (
        <footer className="site-footer">
          <span>LEARN WITH PURPOSE.</span>
          <span>
            TutorConnect · Times shown in your time zone ({localZone()})
          </span>
        </footer>
      )}
    </>
  );
}
