# Vendored pdf.js assets

These files are copied without changes from
`Nostos.Frontend/node_modules/ngx-extended-pdf-viewer/assets` in the
`nostos-rebirth` checkout, so the Android WebView spike runs the same pdf.js
build as the web reader offline. They are debug-only assets and are not in the
release APK.

| File | Source | Licence |
| --- | --- | --- |
| `viewer-6.5.1534.min.mjs` | `ngx-extended-pdf-viewer` 32.1.4 `assets/` (pdf.js fork build 6.5.1534, from upstream pdf.js 6.5.438) | Apache-2.0 |
| `pdf.worker-6.5.1534.min.mjs` | same | Apache-2.0 |
| `viewer-6.5.1534-es5.mjs`, `pdf.worker-6.5.1534-es5.mjs` | same; the legacy build for Chrome 80 and later, which the Android WebView route uses | Apache-2.0 |
| `standard_fonts/*.pfb` | same | Apache-2.0 (pdf.js standard fonts) |

`LICENSE-ngx-extended-pdf-viewer.txt` and `NOTICE-ngx-extended-pdf-viewer.txt`
are copied from the `ngx-extended-pdf-viewer` package.

Not copied here (not needed by these Latin-script fixtures): `cmaps/`
(1,167,747 bytes), `wasm/` (1,388,487 bytes), `pdf.renderer-*` /
`pdf.sandbox-*`, locales and icons. `docs/spikes/pdf-highlights.md` gives the
size of the full asset set for the production estimate.

`../pdf-rects.js` is our own implementation of the web rect rules; it is not
copied from the AGPL-3.0 Nostos.Frontend source. `tools/pdf-harness/run.cjs`
bundles the real `PdfAnnotationManager` from `Nostos.Frontend` in memory and
checks this implementation against it for all reference highlights.
