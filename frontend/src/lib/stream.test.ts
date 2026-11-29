import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, parseEvent, streamChat } from "./api";

function sse(...chunks: string[]) {
  const encoder = new TextEncoder();
  return new Response(
    new ReadableStream({
      start(controller) {
        for (const chunk of chunks) controller.enqueue(encoder.encode(chunk));
        controller.close();
      },
    }),
    { status: 200, headers: { "Content-Type": "text/event-stream" } },
  );
}

afterEach(() => vi.unstubAllGlobals());

describe("parseEvent", () => {
  it("reads the event name and joins data lines", () => {
    expect(parseEvent('event:delta\ndata:{"text":"Hi"}')).toEqual({
      name: "delta",
      data: '{"text":"Hi"}',
    });
    expect(parseEvent("event: done\r\ndata: a\r\ndata: b")).toEqual({
      name: "done",
      data: "a\nb",
    });
  });
});

describe("streamChat", () => {
  it("passes text and activity along and resolves with the final view", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        sse(
          'event:activity\ndata:{"label":"Checking open times"}\n\n',
          'event:delta\ndata:{"text":"Two "}\n\nevent:de',
          'lta\ndata:{"text":"times."}\n\n',
          'event:done\ndata:{"messages":[{"role":"assistant","text":"Two times."}]}\n\n',
        ),
      ),
    );
    const deltas: string[] = [];
    const steps: string[] = [];
    const view = await streamChat<{ messages: unknown[] }>("hi", {
      delta: (t) => deltas.push(t),
      activity: (l) => steps.push(l),
    });
    expect(steps).toEqual(["Checking open times"]);
    expect(deltas.join("")).toBe("Two times.");
    expect(view.messages).toHaveLength(1);
  });

  it("sends the browser's time zone so replies use local time", async () => {
    const fetch = vi.fn(async () =>
      sse('event:done\ndata:{"messages":[]}\n\n'),
    );
    vi.stubGlobal("fetch", fetch);
    await streamChat("hi", { delta: () => {}, activity: () => {} });
    const body = (fetch.mock.calls[0] as unknown[])[1] as RequestInit;
    const params = new URLSearchParams(body.body as URLSearchParams);
    expect(params.get("message")).toBe("hi");
    expect(params.get("timeZone")).toBe(
      Intl.DateTimeFormat().resolvedOptions().timeZone,
    );
  });

  it("turns an error event into an ApiError with its status", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        sse(
          'event:error\ndata:{"status":404,"detail":"Appointment not found."}\n\n',
        ),
      ),
    );
    await expect(
      streamChat("cancel 9", { delta: () => {}, activity: () => {} }),
    ).rejects.toEqual(new ApiError(404, "Appointment not found."));
  });

  it("reports a stream that ends without a result as interrupted", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => sse('event:delta\ndata:{"text":"Hal"}\n\n')),
    );
    const error = await streamChat("hi", {
      delta: () => {},
      activity: () => {},
    }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(0);
  });

  it("uses the problem detail when the stream is refused", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({ status: 429, detail: "Try again in 40 seconds." }),
            {
              status: 429,
            },
          ),
      ),
    );
    await expect(
      streamChat("hi", { delta: () => {}, activity: () => {} }),
    ).rejects.toEqual(new ApiError(429, "Try again in 40 seconds."));
  });
});
