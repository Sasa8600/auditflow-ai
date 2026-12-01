import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { EvalRun } from '../../core/api/api.models';
import { I18n } from '../../core/i18n/i18n.service';
import { QualityPage } from './quality.page';

const RUN: EvalRun = {
  id: 'run-1',
  startedAt: '2026-12-01T10:00:00Z',
  finishedAt: '2026-12-01T10:05:00Z',
  provider: 'ollama',
  model: 'qwen3:8b',
  judged: false,
  scores: {
    routingAccuracy: 0.92,
    factRecall: 0.7,
    citationRate: 0.5,
    relevancyRate: null,
    groundednessRate: null,
    p50LatencyMs: 1200,
    p95LatencyMs: 2500,
  },
  results: [
    {
      caseId: 'vat-0042-it',
      routedAgent: 'DOCUMENT_QA',
      routedCorrectly: true,
      factRecall: 1,
      cited: true,
      relevant: null,
      grounded: null,
      latencyMs: 900,
      answer: '178 [1]',
      error: null,
    },
  ],
};

describe('QualityPage', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [QualityPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(I18n).lang.set('en');
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  function tiles(el: HTMLElement): string[] {
    return [...el.querySelectorAll('.tile .value')].map((t) => t.textContent!.trim());
  }

  it('treats 404 as "no run yet", runs the golden set with the judge, and shows the audit trail', async () => {
    const fixture = TestBed.createComponent(QualityPage);
    const el = fixture.nativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/v1/evals/latest').flush(null, { status: 404, statusText: 'Not Found' });
    backend
      .expectOne((r) => r.url === '/api/v1/audit' && r.params.get('limit') === '20')
      .flush([
        {
          id: 'a-1',
          occurredAt: '2026-12-01T10:00:00Z',
          operation: 'chat',
          agent: 'SPEND_ANALYST',
          provider: 'ollama',
          model: 'qwen3:8b',
          promptTokens: 120,
          completionTokens: 40,
          latencyMs: 800,
          outcome: 'BLOCKED',
          piiRedactions: 2,
          cacheHit: true,
        },
      ]);
    await fixture.whenStable();
    expect(el.textContent).toContain('No evaluation has run yet.');
    const audit = el.querySelector('[data-testid=audit] tbody tr')!.textContent!;
    expect(audit).toContain('120 / 40');
    expect(audit).toContain('2 PII masked');
    expect(audit).toContain('cache');

    fixture.componentInstance.judge.set(true);
    fixture.componentInstance.run();
    await fixture.whenStable();
    expect(el.querySelector('button.primary')?.textContent).toContain('Running');

    const run = backend.expectOne((r) => r.url === '/api/v1/evals/run');
    expect(run.request.params.get('judge')).toBe('true');
    run.flush(RUN);
    TestBed.tick();
    backend.expectOne((r) => r.url === '/api/v1/audit').flush([]);
    await fixture.whenStable();

    expect(tiles(el)).toEqual(['92%', '70%', '50%', 'n/a', 'n/a', '2500 ms']);
    expect(el.querySelector('.tile .value')?.classList).toContain('ok');
    expect(el.querySelector('[data-testid=run-meta]')?.textContent).toContain('qwen3:8b');
    expect(el.textContent).toContain('vat-0042-it');
  });

  it('shows a failed run without losing the page', async () => {
    const fixture = TestBed.createComponent(QualityPage);
    const el = fixture.nativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/v1/evals/latest').flush(RUN);
    backend.expectOne((r) => r.url === '/api/v1/audit').flush([]);
    fixture.componentInstance.run();
    backend
      .expectOne((r) => r.url === '/api/v1/evals/run')
      .flush({ detail: 'model timeout' }, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();

    expect(el.querySelector('.error')?.textContent).toContain('model timeout');
    expect(tiles(el)[0]).toBe('92%');
    expect(el.textContent).toContain('No model calls recorded yet.');
  });
});
