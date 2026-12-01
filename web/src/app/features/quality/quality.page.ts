import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { AuditEvent, EvalRun, EvalScores } from '../../core/api/api.models';
import { errorMessage } from '../../core/api/http';
import { QualityApi } from '../../core/api/quality.api';
import { LocalDatePipe, Percent01Pipe } from '../../core/i18n/format.pipes';
import { MessageKey } from '../../core/i18n/messages';
import { TranslatePipe } from '../../core/i18n/translate.pipe';

type RateMetric = Exclude<keyof EvalScores, 'p50LatencyMs' | 'p95LatencyMs'>;

const RATE_METRICS: RateMetric[] = [
  'routingAccuracy',
  'factRecall',
  'citationRate',
  'relevancyRate',
  'groundednessRate',
];

/** Latest golden-set run (P6) and the AI audit trail (P5). */
@Component({
  selector: 'app-quality-page',
  imports: [TranslatePipe, Percent01Pipe, LocalDatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './quality.page.html',
  styleUrl: './quality.page.scss',
})
export class QualityPage {
  private readonly api = inject(QualityApi);

  readonly judge = signal(false);
  protected readonly running = signal(false);
  protected readonly runError = signal<string | null>(null);

  protected readonly latest = httpResource<EvalRun>(() => '/api/v1/evals/latest');
  /** 404 = no run yet, which is a normal empty state, not an error. */
  protected readonly noRun = computed(() => {
    const error = this.latest.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });
  protected readonly audit = httpResource<AuditEvent[]>(
    () => ({ url: '/api/v1/audit', params: { limit: 20 } }),
    { defaultValue: [] },
  );

  protected readonly metrics = RATE_METRICS;

  protected label(metric: keyof EvalScores): MessageKey {
    return `quality.metric.${metric}` as MessageKey;
  }

  protected tone(value: number | null): string {
    return value === null ? '' : value >= 0.8 ? 'ok' : value >= 0.6 ? 'warn' : 'err';
  }

  protected tokens(e: AuditEvent): string {
    return e.promptTokens === null && e.completionTokens === null
      ? '–'
      : `${e.promptTokens ?? 0} / ${e.completionTokens ?? 0}`;
  }

  run(): void {
    this.running.set(true);
    this.runError.set(null);
    this.api.runEvals(this.judge()).subscribe({
      next: (run) => {
        this.latest.set(run);
        this.running.set(false);
        this.audit.reload();
      },
      error: (err: unknown) => {
        this.runError.set(errorMessage(err));
        this.running.set(false);
      },
    });
  }
}
