/** What the app gives the page through `Bridge.payload()`, and what the page can ask of the app. */
export type Payload = {
  text: string;
  streaming: boolean;
  /** Colours and sizes of the app's theme, set as CSS variables. */
  vars: Record<string, string>;
  dark: boolean;
  deva: boolean;
  labels: { copy: string; canvas: string; diagram: string; expand: string; share: string; diagramFailed: string };
  find: string;
  current: number;
  /** Changes when the current match should be scrolled to; 0 when it should not. */
  seq: number;
  /** The full-screen diagram view, which scrolls and zooms. */
  zoom: boolean;
};

declare global {
  interface Window {
    update?: () => void;
    Bridge: {
      payload(): string;
      height(value: number): void;
      chat(text: string): void;
      copy(text: string): void;
      share(heading: string, shloka: string, meaning: string): void;
      expand(code: string): void;
      sideScroll(value: boolean): void;
      found(seq: number, top: number): void;
    };
  }
}
