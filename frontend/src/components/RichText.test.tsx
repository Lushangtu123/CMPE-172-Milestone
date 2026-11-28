import { describe, expect, it } from "vitest";
import { parseRichText } from "./RichText";

describe("parseRichText", () => {
  it("groups the model's bullet lines into one list between paragraphs", () => {
    const text =
      "Here are two open times:\n• Algebra with Priya, Nov 30 18:15 UTC\n• Physics with Priya, Dec 1 18:15 UTC\n\nWant me to hold one?";
    expect(parseRichText(text)).toEqual([
      { kind: "p", lines: ["Here are two open times:"] },
      {
        kind: "ul",
        items: [
          "Algebra with Priya, Nov 30 18:15 UTC",
          "Physics with Priya, Dec 1 18:15 UTC",
        ],
      },
      { kind: "p", lines: ["Want me to hold one?"] },
    ]);
  });

  it("supports dashes, numbers, and keeps soft line breaks in a paragraph", () => {
    expect(
      parseRichText("Steps\nfirst line\n1. Pick\n2) Confirm\n- note"),
    ).toEqual([
      { kind: "p", lines: ["Steps", "first line"] },
      { kind: "ol", items: ["Pick", "Confirm"] },
      { kind: "ul", items: ["note"] },
    ]);
  });

  it("treats markup as text", () => {
    expect(parseRichText('<img src=x onerror="alert(1)">')).toEqual([
      { kind: "p", lines: ['<img src=x onerror="alert(1)">'] },
    ]);
  });
});

describe("RichText rendering", () => {
  it("renders lists and inline styles, escaping any markup", async () => {
    const { renderToStaticMarkup } = await import("react-dom/server");
    const { RichText } = await import("./RichText");
    const html = renderToStaticMarkup(
      <RichText
        text={"Pick one:\n• **Algebra** at `18:15`\n• <b>Physics</b>"}
      />,
    );
    expect(html).toBe(
      '<div class="rich-text"><p>Pick one:</p><ul><li><strong>Algebra</strong> at <code>18:15</code></li><li>&lt;b&gt;Physics&lt;/b&gt;</li></ul></div>',
    );
  });
});
