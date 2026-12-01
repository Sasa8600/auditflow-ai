# 0014. Angular UI: zoneless signals, runtime EN/IT switch, same-origin nginx proxy

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P7 adds a web UI. It covers upload with live status, chat with streamed tokens, citations and the agent/tool trace, invoices and spend, and eval scores and the audit trail. The UI is in English and Italian, because Italian accountants are the target users. The backend already exists and is stateless; this ADR covers how the UI is built, translated and served.

## Decision
- **Angular 22, standalone components, zoneless, `OnPush` everywhere.** State lives in **signals**. Server data uses **`httpResource`**: the request is a function of signals (filter, selected row), so it re-runs by itself when they change. Imperative actions (upload, run evals, chat) use `HttpClient` observables.
- **Runtime i18n on a signal, not `@angular/localize`.** An `I18n` service holds `lang = signal<'en' | 'it'>`, and an impure `t` pipe reads it. Catalogs are TypeScript objects: `en` defines the keys and `it: Record<MessageKey, string>`, so **a missing Italian string is a compile error**. Money, dates and percentages use `Intl` with the current locale. The language is stored in `localStorage` and also sets `<html lang>`.
- **Chat stream over `HttpClient`, not `EventSource`.** `/chat` is a POST, and `EventSource` only does GET. With `withFetch()`, HttpClient reports `DownloadProgress` events that carry `partialText`. An incremental `SseParser` turns the new text into events. Unsubscribing aborts the fetch, so **Stop** cancels the model call on the server. Interceptors (correlation id) still apply.
- **Model output is never HTML.** Answers are split into text and `[n]` citation segments and rendered with interpolation. There is no `innerHTML`.
- **Same origin.** In dev, `ng serve` proxies `/api` to `:8080`. In containers, unprivileged nginx serves the SPA and proxies `/api`. `/api/v1/chat` has buffering off, and the read timeout is long for `/evals/run`. No CORS configuration is needed in Spring, and nginx sends CSP headers.
- **Tests:** Vitest (the Angular 22 default) with `HttpTestingController`. The CI gate is 80% lines/statements/functions and 70% branches, plus Prettier.

## Consequences
- ➕ One build serves both languages, and switching is instant. The catalogs can be reviewed in a PR diff.
- ➕ No `zone.js`, fewer change-detection surprises, and a smaller bundle (~72 kB gzipped initial).
- ➖ Runtime translation costs a map lookup per binding and change detection. That is negligible at this size.
- ➖ No ICU plural syntax; we use simple `{count}` placeholders. If plurals become important, we would switch to `Intl.PluralRules` or `@angular/localize`.

## Alternatives considered
- **`@angular/localize` (build-time):** the best runtime performance, but one bundle per locale and a page reload to switch language. Extraction to XLIFF is heavier than a TS object for about 100 strings.
- **ngx-translate:** mature, but an extra dependency with RxJS-based APIs. A 40-line signal service does the same job.
- **CORS in Spring:** works, but same-origin is simpler and safer behind a single ingress, which P8 also uses.
