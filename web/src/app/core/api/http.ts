import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';

export const CORRELATION_HEADER = 'X-Correlation-Id';

/** Tags every request so a UI action can be found in the logs, the audit trail and the trace. */
export const correlationIdInterceptor: HttpInterceptorFn = (req, next) =>
  req.headers.has(CORRELATION_HEADER)
    ? next(req)
    : next(req.clone({ setHeaders: { [CORRELATION_HEADER]: newCorrelationId() } }));

export function newCorrelationId(): string {
  return (
    globalThis.crypto?.randomUUID?.() ?? `ui-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

/** Human-readable message from an RFC 9457 problem body, an HTTP error or anything thrown. */
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const body = error.error as { detail?: string; title?: string } | null;
    return body?.detail ?? body?.title ?? (error.status ? `HTTP ${error.status}` : error.message);
  }
  if (error instanceof Error) {
    return error.message;
  }
  return String(error);
}
