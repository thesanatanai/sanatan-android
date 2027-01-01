import { createCodePlugin } from "@streamdown/code";
import { createMathPlugin } from "@streamdown/math";
import { createContext, type ReactNode, useContext, useEffect, useState } from "react";
import { type Components, type CustomRendererProps, Streamdown } from "streamdown";
import { isolateBlocks } from "./blocks";
import type { Payload } from "./bridge";
import { cardImage } from "./capture";

const code = createCodePlugin();
const math = createMathPlugin({ singleDollarTextMath: true });

/** The latest payload. Components are declared once, so an update never remounts what is on screen. */
const Data = createContext<Payload>(null!);
type Children = Readonly<{ children?: ReactNode }>;

/** The text of the first element with this tag inside the card a button sits in. */
const part = (button: Element, tag: string) => button.closest(".gita")?.querySelector(tag)?.textContent?.trim() ?? "";

function Gita({ children }: Children) {
  const { labels, vars } = useContext(Data);
  /** An empty picture tells the app that it could not be made. */
  const share = (card: HTMLElement) =>
    cardImage(card, vars.bg).then(
      (png) => window.Bridge.share(png),
      () => window.Bridge.share(""),
    );
  return (
    <div className="gita">
      <div className="om" aria-hidden="true">ॐ</div>
      {children}
      <div className="actions">
        <button
          type="button"
          onClick={(e) => window.Bridge.copy(["h1", "h2", "meaning"].map((t) => part(e.currentTarget, t)).filter(Boolean).join("\n\n"))}
        >
          {labels.copy}
        </button>
        <button
          type="button"
          onClick={(e) => share(e.currentTarget.closest<HTMLElement>(".gita")!)}
        >
          {labels.share}
        </button>
      </div>
    </div>
  );
}

const METER_LEVELS = ["bad", "warning", "good"];

/** The colour level of a `<meter>`, by the rules browsers use for low, high and optimum. */
function meterLevel(value: number, min: number, max: number, low: number, high: number, optimum: number) {
  const region = (n: number) => (n < low ? 0 : n > high ? 2 : 1);
  return METER_LEVELS[2 - Math.abs(region(value) - region(optimum))];
}

function Meter(props: Readonly<Record<string, unknown>>) {
  const number = (name: string, fallback: number) => {
    const n = Number(props[name] ?? Number.NaN);
    return Number.isFinite(n) ? n : fallback;
  };
  const min = number("min", 0);
  const max = Math.max(number("max", 1), min);
  const value = Math.min(Math.max(number("value", 0), min), max);
  const level = meterLevel(value, min, max, number("low", min), number("high", max), number("optimum", (min + max) / 2));
  return (
    <span className={`meter ${level}`} role="meter" aria-valuenow={value} aria-valuemin={min} aria-valuemax={max}>
      <span style={{ width: `${max > min ? ((value - min) / (max - min)) * 100 : 0}%` }} />
    </span>
  );
}

let diagrams = 0;

function Diagram({ code: source, isIncomplete: incomplete }: CustomRendererProps) {
  const data = useContext(Data);
  const [drawn, setDrawn] = useState<{ svg?: string; failed?: boolean }>({});
  const theme = JSON.stringify(data.vars);

  useEffect(() => {
    if (incomplete) return;
    let stale = false;
    const v = data.vars;
    import("mermaid")
      .then(async ({ default: mermaid }) => {
        mermaid.initialize({
          startOnLoad: false,
          suppressErrorRendering: true,
          securityLevel: "strict",
          theme: "base",
          fontFamily: "sans-serif",
          themeVariables: {
            darkMode: data.dark,
            background: v.bg,
            primaryColor: v.variant,
            primaryTextColor: v.fg,
            primaryBorderColor: v.primary,
            lineColor: v.muted,
            textColor: v.fg,
            tertiaryColor: v.low,
          },
        });
        const { svg } = await mermaid.render(`diagram-${++diagrams}`, source);
        if (!stale) setDrawn({ svg });
      })
      .catch(() => !stale && setDrawn({ failed: true }));
    return () => {
      stale = true;
    };
  }, [source, incomplete, theme, data.dark]);

  return (
    <div className="diagram">
      {!data.zoom && (
        <div className="diagram-head">
          <span>{data.labels.diagram}</span>
          <button type="button" onClick={() => window.Bridge.copy(source)}>{data.labels.copy}</button>
          {!drawn.failed && !incomplete && (
            <button type="button" onClick={() => window.Bridge.expand(source)}>{data.labels.expand}</button>
          )}
        </div>
      )}
      {drawn.svg && (
        <div
          className="diagram-area"
          onClick={() => !data.zoom && window.Bridge.expand(source)}
          dangerouslySetInnerHTML={{ __html: drawn.svg }}
        />
      )}
      {drawn.failed && <p className="note">{data.labels.diagramFailed}</p>}
      {!drawn.svg && <pre>{source}</pre>}
    </div>
  );
}

function Canvas({ children }: Children) {
  const { labels } = useContext(Data);
  return (
    <div className="canvas">
      <div className="canvas-head">
        <span>{labels.canvas}</span>
        <button type="button" onClick={(e) => window.Bridge.copy((e.currentTarget.closest(".canvas")!.lastElementChild as HTMLElement).innerText.trim())}>
          {labels.copy}
        </button>
      </div>
      <div className="canvas-body">{children}</div>
    </div>
  );
}

function ChatButton({ children }: Children) {
  const { streaming } = useContext(Data);
  return (
    <button type="button" className="chat-btn" disabled={streaming} onClick={(e) => window.Bridge.chat(e.currentTarget.textContent!.trim())}>
      {children}
    </button>
  );
}

const components = {
  gita: Gita,
  timeline: ({ children }: Children) => <ol className="timeline">{children}</ol>,
  event: ({ children }: Children) => <li>{children}</li>,
  canvas: Canvas,
  "chat-btn": ChatButton,
  meter: Meter,
  // Nothing is loaded from the network, so a picture is offered as a link.
  img: ({ src, alt }: { src?: unknown; alt?: string }) => <a href={typeof src === "string" ? src : undefined}>{alt || "🖼"}</a>,
} as unknown as Components;

const plugins = { code, math, renderers: [{ language: "mermaid", component: Diagram }] };

const allowedTags = {
  gita: [],
  meaning: [],
  timeline: [],
  event: [],
  time: [],
  canvas: [],
  badge: ["type"],
  "chat-btn": [],
  meter: ["min", "max", "low", "high", "optimum", "value"],
};

export function Reply({ data }: Readonly<{ data: Payload }>) {
  const theme = data.dark ? "slack-dark" : "github-light";
  return (
    <Data.Provider value={data}>
      <Streamdown
        mode={data.streaming ? "streaming" : "static"}
        isAnimating={data.streaming}
        plugins={plugins}
        allowedTags={allowedTags}
        components={components}
        literalTagContent={["chat-btn", "badge", "meter"]}
        shikiTheme={[theme, theme]}
        controls={{ code: { download: false }, table: { download: false, fullscreen: false } }}
        // Nothing scrolls up and down inside a reply: the chat list does the scrolling.
        codeBlockMaxHeight={0}
        tableMaxHeight={0}
        lineNumbers={false}
        // The app opens a tapped link itself.
        linkSafety={{ enabled: false }}
      >
        {isolateBlocks(data.text)}
      </Streamdown>
    </Data.Provider>
  );
}
