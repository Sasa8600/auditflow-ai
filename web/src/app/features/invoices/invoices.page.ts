import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { Finding, InvoiceSummary, SpendBucket } from '../../core/api/api.models';
import { LocalDatePipe, MoneyPipe } from '../../core/i18n/format.pipes';
import { TranslatePipe } from '../../core/i18n/translate.pipe';

/**
 * Invoices, their compliance findings and monthly spend. Data comes from {@code httpResource}:
 * each request is derived from signals and re-runs by itself when the filter or selection changes.
 */
@Component({
  selector: 'app-invoices-page',
  imports: [TranslatePipe, MoneyPipe, LocalDatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './invoices.page.html',
  styleUrl: './invoices.page.scss',
})
export class InvoicesPage {
  readonly supplier = signal('');
  readonly selected = signal<string | null>(null);

  protected readonly invoices = httpResource<InvoiceSummary[]>(
    () => ({
      url: '/api/v1/invoices',
      params: { limit: 50, ...(this.supplier() ? { supplier: this.supplier() } : {}) },
    }),
    { defaultValue: [] },
  );

  protected readonly spend = httpResource<SpendBucket[]>(() => '/api/v1/invoices/spend/monthly', {
    defaultValue: [],
  });

  protected readonly findings = httpResource<Finding[]>(
    () => {
      const id = this.selected();
      return id ? `/api/v1/invoices/${encodeURIComponent(id)}/findings` : undefined;
    },
    { defaultValue: [] },
  );

  protected readonly maxSpend = computed(() =>
    Math.max(1, ...this.spend.value().map((b) => b.totalGross)),
  );

  toggle(documentId: string): void {
    this.selected.update((current) => (current === documentId ? null : documentId));
  }

  protected severity(s: string): string {
    return s === 'HIGH' ? 'err' : s === 'WARN' ? 'warn' : '';
  }
}
