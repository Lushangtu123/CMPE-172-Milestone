import { Fragment, type ReactNode } from "react";

/*
 * A small, safe formatter for assistant replies. It understands what the model is told to
 * produce (paragraphs and "•" bullet lines) plus "-", "*" and "1." lists, **bold** and
 * `code`. It only ever builds React elements from text, never HTML, so model output cannot
 * inject markup or links.
 */
export type Item = { text: string; children: string[] };
export type Block =
  { kind: "p"; lines: string[] } | { kind: "ul" | "ol"; items: Item[] };

const BULLET = /^(\s*)[•\-*]\s+(.*)$/;
const NUMBERED = /^(\s*)\d+[.)]\s+(.*)$/;

export function parseRichText(text: string): Block[] {
  const blocks: Block[] = [];
  for (const raw of text.replace(/\r\n?/g, "\n").split("\n")) {
    const line = raw.trimEnd();
    const bullet = BULLET.exec(line);
    const numbered = bullet ? null : NUMBERED.exec(line);
    const last = blocks[blocks.length - 1];
    if (!line.trim()) {
      blocks.push({ kind: "p", lines: [] }); // paragraph break
    } else if (bullet || numbered) {
      const [, indent, text] = (bullet ?? numbered)!;
      const parent =
        last && last.kind !== "p"
          ? last.items[last.items.length - 1]
          : undefined;
      // An indented bullet under a list item is one of its sub-points.
      if (indent!.length >= 2 && parent) parent.children.push(text!);
      else {
        const kind = bullet ? "ul" : "ol";
        const item = { text: text!, children: [] };
        if (last && last.kind === kind) last.items.push(item);
        else blocks.push({ kind, items: [item] });
      }
    } else if (last && last.kind === "p") {
      last.lines.push(line.trim());
    } else {
      blocks.push({ kind: "p", lines: [line.trim()] });
    }
  }
  return blocks.filter((b) => (b.kind === "p" ? b.lines.length > 0 : true));
}

/** **bold** and `code` inside one line. */
export function inline(text: string): ReactNode[] {
  return text.split(/(\*\*[^*]+\*\*|`[^`]+`)/g).map((part, i) => {
    if (part.length > 4 && part.startsWith("**") && part.endsWith("**"))
      return <strong key={i}>{part.slice(2, -2)}</strong>;
    if (part.length > 2 && part.startsWith("`") && part.endsWith("`"))
      return <code key={i}>{part.slice(1, -1)}</code>;
    return <Fragment key={i}>{part}</Fragment>;
  });
}

function ListItem({ item }: { item: Item }) {
  return (
    <li>
      {inline(item.text)}
      {item.children.length > 0 && (
        <ul>
          {item.children.map((child, k) => (
            <li key={k}>{inline(child)}</li>
          ))}
        </ul>
      )}
    </li>
  );
}

export function RichText({ text }: { text: string }) {
  return (
    <div className="rich-text">
      {parseRichText(text).map((block, i) =>
        block.kind === "p" ? (
          <p key={i}>
            {block.lines.map((line, j) => (
              <Fragment key={j}>
                {j > 0 && <br />}
                {inline(line)}
              </Fragment>
            ))}
          </p>
        ) : block.kind === "ul" ? (
          <ul key={i}>
            {block.items.map((item, j) => (
              <ListItem key={j} item={item} />
            ))}
          </ul>
        ) : (
          <ol key={i}>
            {block.items.map((item, j) => (
              <ListItem key={j} item={item} />
            ))}
          </ol>
        ),
      )}
    </div>
  );
}
