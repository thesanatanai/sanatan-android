import { toPng } from "html-to-image";

const WIDTH = 1080;
/** A longer card is drawn smaller, because phones refuse very tall pictures. */
const MAX_HEIGHT = 6000;
/** Room around the card, so its border and rounded corners show. */
const MARGIN = 16;

/**
 * A PNG of a card exactly as it is drawn here (same theme, fonts and layout), without its buttons,
 * as a `data:` URL.
 */
export async function cardImage(card: HTMLElement, background: string) {
  const copy = card.cloneNode(true) as HTMLElement;
  copy.querySelector(".actions")?.remove();
  copy.style.margin = "0";

  const frame = document.createElement("div");
  frame.style.cssText = `display: flow-root; box-sizing: border-box; padding: ${MARGIN}px; width: ${card.offsetWidth + MARGIN * 2}px`;
  frame.append(copy);
  // Out of sight, but laid out. The holder is what moves, so the picture itself is not shifted.
  const holder = document.createElement("div");
  holder.style.cssText = "position: absolute; left: -10000px; top: 0";
  holder.append(frame);
  document.body.append(holder);

  try {
    await document.fonts.ready;
    const { offsetWidth: width, offsetHeight: height } = frame;
    return await toPng(frame, {
      width,
      height,
      backgroundColor: background,
      pixelRatio: Math.min(WIDTH / width, MAX_HEIGHT / height),
    });
  } finally {
    holder.remove();
  }
}
