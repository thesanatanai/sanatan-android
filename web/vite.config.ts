import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// The app serves these files from its assets (ui/markdown/MarkdownView.kt). Libraries a reply does not
// use (diagrams, code grammars) stay in chunks of their own and are never loaded.
export default defineConfig({
  base: "./",
  plugins: [react(), tailwindcss()],
  build: {
    target: "chrome111",
    // A data: URL font would be refused by the page's Content Security Policy.
    assetsInlineLimit: 0,
    modulePreload: { polyfill: false },
    chunkSizeWarningLimit: 4000,
    reportCompressedSize: false,
    // The licences of everything bundled, shipped in the APK next to the page.
    license: { fileName: "licenses.md" },
  },
});
