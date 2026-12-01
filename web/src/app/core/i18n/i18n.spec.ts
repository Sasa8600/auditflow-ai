import { TestBed } from '@angular/core/testing';
import { I18n } from './i18n.service';
import { LocalDatePipe, MoneyPipe, Percent01Pipe } from './format.pipes';
import { en, it as itMessages } from './messages';

describe('I18n', () => {
  let i18n: I18n;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({});
    i18n = TestBed.inject(I18n);
    i18n.lang.set('en');
  });

  it('has the same keys in both catalogs', () => {
    expect(Object.keys(itMessages).sort()).toEqual(Object.keys(en).sort());
  });

  it('translates, interpolates and switches language at runtime', () => {
    expect(i18n.t('nav.invoices')).toBe('Invoices');
    expect(i18n.t('invoices.count', { count: 3 })).toBe('3 invoices');
    i18n.toggle();
    expect(i18n.lang()).toBe('it');
    expect(i18n.t('nav.invoices')).toBe('Fatture');
    expect(i18n.locale()).toBe('it-IT');
  });

  it('leaves unknown placeholders untouched and persists the choice', () => {
    expect(i18n.t('upload.failed', {})).toBe('Upload failed: {message}');
    i18n.lang.set('it');
    TestBed.tick();
    expect(localStorage.getItem('auditflow.lang')).toBe('it');
    expect(document.documentElement.lang).toBe('it');
  });

  it('formats money, dates and rates per locale', () => {
    const money = TestBed.runInInjectionContext(() => new MoneyPipe());
    const date = TestBed.runInInjectionContext(() => new LocalDatePipe());
    const pct = TestBed.runInInjectionContext(() => new Percent01Pipe());
    expect(money.transform(1028)).toContain('1,028.00');
    expect(pct.transform(null)).toBe('n/a');
    i18n.lang.set('it');
    expect(money.transform(12345.5)).toMatch(/12\.345,50/);
    expect(date.transform('2026-10-31')).toContain('2026');
    expect(pct.transform(0.875)).toMatch(/88\s?%/);
    expect(money.transform(null)).toBe('');
  });
});
