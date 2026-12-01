# P7 code walkthrough: Angular UI (EN/IT)

Phase 7 adds `web/`, an Angular 22 single-page app that uses every API from P1–P6:
- upload with live status
- chat with streamed tokens, the agent/tool trace and citations
- invoices with findings and monthly spend
- the latest golden-set scores and the AI audit trail

It is zoneless, signal-based and fully translated EN/IT at runtime.

![Chat in Italian](images/ui-chat-it.png)
![Invoices in Italian](images/ui-invoices-it.png)

## 1. The big picture

```
Browser ──▶ nginx (web image, :8080)
              ├─ /            → SPA (index.html, hashed bundles cached 1y)
              ├─ /api/v1/chat → api-service (proxy_buffering off: SSE)
              └─ /api/**      → api-service
ng serve (dev :4200) ──proxy.conf.json──▶ api-service :8080

App (shell: nav + EN/IT toggle)
 ├─ /documents  UploadPage   POST /documents → poll GET /documents/{id} until INDEXED|FAILED
 ├─ /chat       ChatPage     POST /chat (SSE) → meta · tool · token · final · error
 ├─ /invoices   InvoicesPage httpResource: /invoices?supplier · /spend/monthly · /{id}/findings
 └─ /quality    QualityPage  httpResource: /evals/latest · /audit; POST /evals/run?judge
```

## 2. Files

| Path | Role |
|---|---|
| `core/api/api.models.ts` | TypeScript mirrors of the Java DTOs; `ChatStreamEvent` is a discriminated union on `type` |
| `core/api/http.ts` | `correlationIdInterceptor` (`X-Correlation-Id`), `errorMessage()` for RFC 9457 problems |
| `core/api/documents.api.ts`, `chat.api.ts`, `quality.api.ts` | Imperative calls (upload, chat stream, run evals) |
| `core/sse/sse-parser.ts` | Incremental WHATWG SSE parser (CRLF, multi-line data, comments, split chunks) |
| `core/i18n/messages.ts` | `en` catalog (`as const`) defines `MessageKey`; `it: Record<MessageKey, string>` |
| `core/i18n/i18n.service.ts` | `lang` signal, `locale` computed, `t(key, params)`, persists to `localStorage`, sets `<html lang>` |
| `core/i18n/translate.pipe.ts`, `format.pipes.ts` | `t`, `money`, `localDate`, `percent01`, all impure so a language switch re-renders |
| `features/upload/upload.page.*` | Drag-and-drop, per-file status with pipeline dots; `STATUS_POLL_MS` token for tests |
| `features/chat/chat.page.*`, `answer-segments.ts` | Turns as a signal array; tokens appended; `[n]` → anchor to the source |
| `features/invoices/invoices.page.*` | `httpResource` driven by `supplier` and `selected` signals; CSS bar chart |
| `features/quality/quality.page.*` | Score tiles coloured by threshold; 404 → "no run yet"; audit table |
| `Dockerfile`, `nginx/default.conf.template` | Node build stage → nginx-unprivileged, `API_URL` substituted at start, CSP |

## 3. Walking through a chat turn

1. `ChatPage.send()` appends two turns: the user turn, and an empty assistant turn with `streaming: true`. `busy` is a `computed` over the turns, so the button turns into **Stop**.
2. `ChatApi.stream()` posts with `observe: 'events', reportProgress: true, responseType: 'text'`. With the fetch backend, each `DownloadProgress` event carries `partialText` (everything so far). The API keeps how much it has seen and feeds only the new suffix to `SseParser`.
3. Each parsed `{event, data}` becomes a typed `ChatStreamEvent`, and `apply()` switches on it:
   - `meta` sets `conversationId` and the agent badge
   - `tool` adds a chip, with the arguments in the tooltip
   - `token` appends text
   - `final` replaces the text with the full answer and attaches the citations
   - `error` shows the server's message
4. `segments()` splits `"… 178,00 EUR [1]."` into `text / cite(1) / text`. The template renders `[1]` as `<a href="#src-…-1">`, which points at the source list item. The model's text never reaches `innerHTML`.
5. The next message sends the stored `conversationId`, so the server-side chat memory (P4) continues the conversation.

## 4. Patterns and Angular features

- **Signals for state:** `signal`, `computed`, `effect` (persists the language). There are no `BehaviorSubject` stores.
- **`httpResource`:** a declarative GET derived from signals. It exposes `value()`, `isLoading()`, `error()`, `hasValue()`, `reload()` and `set()`. `set()` is used after a run to show the new result without a refetch.
- **Zoneless + `OnPush`:** change detection runs when a signal read in the template changes, or when an event or HTTP response marks the view.
- **New control flow:** `@if / @else if`, `@for … track`, `@let`.
- **Lazy routes:** `loadComponent` per page; `withComponentInputBinding()` is ready for route params.
- **Functional interceptor:** `HttpInterceptorFn`.
- **Typed i18n catalogs:** a missing translation fails the build.
- **DI token with a factory default:** `STATUS_POLL_MS` is overridden in tests, so fake timers advance exactly one poll.

## 5. Tests (Vitest + jsdom)

| Spec | What it proves |
|---|---|
| `sse-parser.spec` | Named events, optional space, CRLF, events split across chunks, multi-line data, comments |
| `http.spec` | Correlation id added unless present; problem `detail` first |
| `i18n.spec` | Same keys in EN and IT; interpolation; runtime switch; persistence; `it-IT` money `12.345,50 €` |
| `upload.page.spec` | Upload → poll → INDEXED stops polling (fake timers); 415 problem detail shown |
| `chat.api.spec` | Progress chunks → typed events in order; request body; history URL encoding |
| `chat.page.spec` | Agent badge, tool chip, caret while streaming, citations linked, conversation id reused, Stop unsubscribes |
| `invoices.page.spec` | Bars scaled to the max; row click loads findings; filter signal re-queries |
| `quality.page.spec` | 404 → empty state; run with judge; tiles `92% … n/a`; failed run keeps the last result |
| `app.spec` | Header switch changes the shell text to Italian |

Coverage is about 96% of lines. The CI gate is set in `angular.json` (`coverageThresholds`).

## 6. Run it

```bash
cd web && npm ci && npm start                         # http://localhost:4200, proxies /api to :8080
npm test                                             # Vitest
docker compose -f deploy/docker-compose.yml --profile ui up -d --build web   # http://localhost:4200 via nginx
```

## 7. Interview Q&A

**Q1. Why zoneless and signals?**
Zone.js patches every async API and triggers change detection on anything. With signals, Angular knows exactly which views read which state, so updates are targeted, there is less magic, and the bundle is smaller. HTTP is still RxJS where streams matter (chat, polling), and `toSignal` or `httpResource` connect the two.

**Q2. How do you stream a POST response in Angular when `EventSource` is GET-only?**
Use `HttpClient` with `withFetch()`, `observe: 'events'` and `reportProgress: true`. Each `DownloadProgress` event carries `partialText`. I feed the new part to an incremental SSE parser that keeps unfinished events between chunks. Unsubscribing aborts the fetch, and interceptors and testing tools keep working.

**Q3. Runtime i18n or `@angular/localize`?**
`@angular/localize` builds one bundle per locale. It is fastest at runtime, but switching language means a reload and the deploy is per locale. For two languages and about 100 strings, a signal-based service with typed catalogs gives instant switching, compile-time completeness, and locale-aware `Intl` formatting. If plurals or many locales came in, I would move to `@angular/localize`.

**Q4. How do you avoid XSS when rendering LLM output?**
Never bind model text to `innerHTML`. The answer is split into plain-text segments and citation markers, and Angular interpolation escapes everything. nginx adds a strict CSP (`default-src 'self'`) as a second layer.

**Q5. What does `httpResource` give you over `HttpClient` + `subscribe`?**
The request is a reactive function of signals. When the filter or selection signal changes, it cancels the old request and starts a new one. Loading, error and value are signals, so the template needs no manual subscription, unsubscription or race handling. For mutations (POST) I still use `HttpClient`.

**Q6. How is the UI deployed without CORS?**
Same origin. nginx serves the SPA and reverse-proxies `/api` to `api-service`, and in dev `ng serve` does the same with `proxy.conf.json`. SSE needs `proxy_buffering off`, otherwise tokens arrive all at once. In P8 the Kubernetes ingress routes `/` and `/api` the same way.
