import type { Session } from "./types";

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}

let csrf: Session["csrf"] | undefined;
export async function getSession(): Promise<Session> {
  const session = await api<Session>("/api/session");
  csrf = session.csrf;
  return session;
}

type Options = {
  data?: Record<string, string | number>;
  signal?: AbortSignal;
  timeout?: number;
};
export async function api<T = void>(
  path: string,
  options: Options = {},
): Promise<T> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeout ?? 15000);
  const headers = new Headers({ Accept: "application/json" });
  if (options.data) {
    headers.set("Content-Type", "application/x-www-form-urlencoded");
    if (csrf) headers.set(csrf.headerName, csrf.token);
  }
  try {
    const response = await fetch(path, {
      method: options.data ? "POST" : "GET",
      headers,
      credentials: "same-origin",
      cache: "no-store",
      signal: options.signal
        ? AbortSignal.any([options.signal, controller.signal])
        : controller.signal,
      body: options.data
        ? new URLSearchParams(
            Object.entries(options.data).map(([k, v]) => [k, String(v)]),
          )
        : undefined,
    });
    const body =
      response.status === 204
        ? undefined
        : await response.json().catch(() => undefined);
    if (!response.ok) {
      if (
        response.status === 401 &&
        path !== "/login" &&
        typeof window !== "undefined"
      )
        window.dispatchEvent(new Event("session-expired"));
      // Errors are RFC 9457 problem details; `message` mirrors `detail` for older clients.
      const message =
        body?.detail ||
        body?.message ||
        (response.status === 403
          ? "Your session or permissions changed. Refresh the page and try again."
          : "Unable to complete this request. Please try again.");
      throw new ApiError(response.status, message);
    }
    if (response.status !== 204 && body === undefined)
      throw new ApiError(
        502,
        "The server returned an unexpected response. Please refresh the page.",
      );
    return body as T;
  } catch (error) {
    if (error instanceof ApiError || options.signal?.aborted) throw error;
    throw new ApiError(
      0,
      options.data
        ? "The connection was interrupted. Check your appointments before trying this action again."
        : "Cannot reach TutorConnect. Check your connection and try again.",
    );
  } finally {
    clearTimeout(timer);
  }
}

/** One Server-Sent Events block ("event: x\ndata: {...}") as name and raw data. */
export function parseEvent(block: string): { name?: string; data: string } {
  let name: string | undefined;
  const data: string[] = [];
  for (const line of block.replace(/\r/g, "").split("\n")) {
    if (line.startsWith("event:")) name = line.slice(6).trim();
    else if (line.startsWith("data:"))
      data.push(line.slice(5).replace(/^ /, ""));
  }
  return { name, data: data.join("\n") };
}

export type StreamHandlers = {
  delta: (text: string) => void;
  activity: (label: string) => void;
};

const INTERRUPTED =
  "The connection was interrupted. Check your appointments before trying this action again.";

/**
 * Sends a chat message and reads the reply as it is generated. Resolves with the final
 * conversation; rejects with the same ApiError statuses as `api()` (0 = interrupted).
 */
/** The browser's IANA zone, so the assistant can speak in local time; the server falls back to UTC. */
export function browserTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
  } catch {
    return "UTC";
  }
}

export async function streamChat<T>(
  message: string,
  handlers: StreamHandlers,
  options: { signal?: AbortSignal } = {},
): Promise<T> {
  const headers = new Headers({
    Accept: "text/event-stream",
    "Content-Type": "application/x-www-form-urlencoded",
  });
  if (csrf) headers.set(csrf.headerName, csrf.token);
  let response: Response;
  try {
    response = await fetch("/api/customer/ai/chat/stream", {
      method: "POST",
      headers,
      credentials: "same-origin",
      cache: "no-store",
      body: new URLSearchParams({ message, timeZone: browserTimeZone() }),
      signal: options.signal,
    });
  } catch {
    throw new ApiError(0, INTERRUPTED);
  }
  if (!response.ok || !response.body) {
    const body = await response.json().catch(() => undefined);
    if (response.status === 401 && typeof window !== "undefined")
      window.dispatchEvent(new Event("session-expired"));
    throw new ApiError(
      response.status,
      body?.detail ||
        body?.message ||
        "Unable to complete this request. Please try again.",
    );
  }
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  let result: T | undefined;
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += value.replace(/\r\n/g, "\n");
      let end: number;
      while ((end = buffer.indexOf("\n\n")) >= 0) {
        const { name, data } = parseEvent(buffer.slice(0, end));
        buffer = buffer.slice(end + 2);
        if (!name || !data) continue;
        const payload = JSON.parse(data);
        if (name === "delta") handlers.delta(payload.text ?? "");
        else if (name === "activity") handlers.activity(payload.label ?? "");
        else if (name === "done") result = payload as T;
        else if (name === "error")
          throw new ApiError(
            payload.status ?? 503,
            payload.detail ?? "Unable to complete this request.",
          );
      }
    }
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(0, INTERRUPTED);
  }
  if (result === undefined) throw new ApiError(0, INTERRUPTED);
  return result;
}
