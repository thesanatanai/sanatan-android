# Third-party notices

| Component | Where | Licence |
| --- | --- | --- |
| Streamdown, `@streamdown/code`, `@streamdown/math` | npm, bundled from `web/` | Apache 2.0 |
| React, Mermaid, Shiki, Tailwind CSS, html-to-image | npm, bundled from `web/` | MIT |
| KaTeX (with its fonts) | npm, bundled from `web/` | MIT; its fonts are under the SIL Open Font License 1.1 |
| Manrope | `app/src/main/res/font/manrope_*.ttf` | SIL Open Font License 1.1 |
| The Seasons | `app/src/main/res/font/the_seasons_*.ttf` | Copied from the `the-seasons` folder of thesanatanai/sanatanai; check the font's own licence before redistributing |
| Noto Sans Devanagari, Noto Serif Devanagari | `app/src/main/res/font/noto_*_devanagari_*.ttf` | SIL Open Font License 1.1 |

The build writes the licence texts of every npm package in the reply page to `assets/chat/licenses.md` inside the APK. Exact versions are in `web/package-lock.json`.
