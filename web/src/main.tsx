import { flushSync } from "react-dom";
import { createRoot } from "react-dom/client";
import "katex/dist/katex.min.css";
import "./style.css";
import type { Payload } from "./bridge";
import { Reply } from "./Reply";
import { highlight } from "./search";

const root = document.getElementById("root")!;
const html = document.documentElement;
const react = createRoot(root);
let data: Payload | undefined;
let height = 0;
let queued = false;

// Streamdown copies through the browser's clipboard; the app's own copy also tells the user.
Object.defineProperty(navigator, "clipboard", {
  configurable: true,
  value: {
    writeText: async (text: string) => window.Bridge.copy(text),
    write: async (items: ClipboardItem[]) => window.Bridge.copy(await (await items[0].getType("text/plain")).text()),
  },
});

/** Runs once per frame after anything on the page changes: code colours and diagrams arrive late. */
function measure() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    if (!data) return;
    if (data.find || CSS.highlights?.size) highlight(root, data.find, data.current, data.seq);
    const next = Math.ceil(root.getBoundingClientRect().height);
    if (next !== height) window.Bridge.height((height = next));
  });
}

window.update = () => {
  const raw = window.Bridge.payload();
  if (!raw) return; // the app calls again when there is something to draw
  data = JSON.parse(raw) as Payload;
  for (const [name, value] of Object.entries(data.vars)) html.style.setProperty(`--${name}`, value);
  html.classList.toggle("dark", data.dark);
  html.classList.toggle("deva", data.deva);
  html.classList.toggle("zoom", data.zoom);
  flushSync(() => react.render(<Reply data={data!} />));
  measure();
};

// Tells the app when a finger starts on something that scrolls sideways, so the drawer does not take the swipe.
document.addEventListener(
  "touchstart",
  (e) => {
    let el = e.target instanceof Element ? e.target : (e.target as Node).parentElement;
    let wide = false;
    for (; el && el !== root && !wide; el = el.parentElement) {
      wide = el.scrollWidth > el.clientWidth + 1 && /auto|scroll/.test(getComputedStyle(el).overflowX);
    }
    window.Bridge.sideScroll(wide);
  },
  { passive: true },
);

new ResizeObserver(measure).observe(root);
new MutationObserver(measure).observe(root, { childList: true, subtree: true, characterData: true });
window.update();
