import { Pipe, PipeTransform, inject } from '@angular/core';
import { I18n } from './i18n.service';

/** Locale-aware money: 1028 → "€1,028.00" (en) / "1.028,00 €" (it). */
@Pipe({ name: 'money', pure: false })
export class MoneyPipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(value: number | null | undefined, currency = 'EUR'): string {
    if (value === null || value === undefined) {
      return '';
    }
    return new Intl.NumberFormat(this.i18n.locale(), { style: 'currency', currency }).format(value);
  }
}

/** Locale-aware date (ISO date or instant). */
@Pipe({ name: 'localDate', pure: false })
export class LocalDatePipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(value: string | null | undefined, withTime = false): string {
    if (!value) {
      return '';
    }
    const date = /^\d{4}-\d{2}-\d{2}$/.test(value)
      ? new Date(`${value}T00:00:00`)
      : new Date(value);
    return new Intl.DateTimeFormat(this.i18n.locale(), {
      dateStyle: 'medium',
      ...(withTime ? { timeStyle: 'short' } : {}),
    }).format(date);
  }
}

/** 0..1 → "87%"; null → "n/a" in the current language. */
@Pipe({ name: 'percent01', pure: false })
export class Percent01Pipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(value: number | null | undefined): string {
    if (value === null || value === undefined) {
      return this.i18n.t('common.na');
    }
    return new Intl.NumberFormat(this.i18n.locale(), {
      style: 'percent',
      maximumFractionDigits: 0,
    }).format(value);
  }
}
