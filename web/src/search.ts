/** Search in chat. Skips what core/PlainText.kt in the app leaves out, so both count the same matches. */
const SKIP = ".katex, .diagram, .canvas-head, .meter, button, svg, [data-streamdown='code-block-header']";
const BLOCKS = "p, li, td, th, pre, h1, h2, h3, h4, h5, h6, div, blockquote, time, meaning";

const fold = (text: string) =>
  Array.from(text, (c) => (c.toLowerCase().length === c.length ? c.toLowerCase() : c)).join("");

function matches(root: Element, find: string) {
  const needle = fold(find);
  const out: Range[] = [];
  if (!needle.trim()) return out;
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  let parts: { node: Text; start: number }[] = [];
  let text = "";
  let block: Element | null = null;
  const flush = () => {
    const hay = fold(text);
    let part = 0;
    for (let at = hay.indexOf(needle); at >= 0; at = hay.indexOf(needle, at + needle.length)) {
      const end = at + needle.length;
      while (part + 1 < parts.length && parts[part + 1].start <= at) part++;
      let last = part;
      while (last + 1 < parts.length && parts[last + 1].start < end) last++;
      const range = document.createRange();
      range.setStart(parts[part].node, at - parts[part].start);
      range.setEnd(parts[last].node, end - parts[last].start);
      out.push(range);
    }
    parts = [];
    text = "";
  };
  for (let node = walker.nextNode() as Text | null; node; node = walker.nextNode() as Text | null) {
    const element = node.parentElement!;
    if (element.closest(SKIP)) continue;
    const parent = element.closest(BLOCKS);
    if (parent !== block) flush();
    block = parent;
    parts.push({ node, start: text.length });
    text += node.data;
  }
  flush();
  return out;
}

let answered = 0;

export function highlight(root: Element, find: string, current: number, seq: number) {
  const ranges = matches(root, find);
  // The app counts in the Markdown, the page in what is drawn; stay in range if they differ.
  const active = current < 0 ? undefined : ranges[Math.min(current, ranges.length - 1)];
  if (window.Highlight && CSS.highlights) {
    CSS.highlights.clear();
    if (ranges.length) CSS.highlights.set("find", new Highlight(...ranges));
    if (active) {
      const top = new Highlight(active);
      top.priority = 1;
      CSS.highlights.set("find-current", top);
    }
  }
  if (!active || !seq || seq === answered) return;
  answered = seq;
  const wide = active.startContainer.parentElement!.closest("pre, table")?.parentElement;
  if (wide) wide.scrollLeft += active.getBoundingClientRect().left - wide.getBoundingClientRect().left - wide.clientWidth / 2;
  window.Bridge.found(seq, active.getBoundingClientRect().top);
}
