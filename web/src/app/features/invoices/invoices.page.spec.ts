import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { I18n } from '../../core/i18n/i18n.service';
import { InvoicesPage } from './invoices.page';

const INVOICE = {
  documentId: 'doc-1',
  invoiceNumber: '2026/0042',
  issueDate: '2026-11-12',
  supplierName: 'Studio Rossi',
  supplierVat: 'IT01234567897',
  customerName: 'Bianchi Logistica',
  currency: 'EUR',
  totalNet: 850,
  totalVat: 178,
  totalGross: 1028,
  source: 'FATTURAPA_XML',
  confidence: 1,
};

describe('InvoicesPage', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [InvoicesPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(I18n).lang.set('en');
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('lists invoices with spend bars, filters by supplier and loads findings on click', async () => {
    const fixture = TestBed.createComponent(InvoicesPage);
    const el = fixture.nativeElement as HTMLElement;
    TestBed.tick();

    backend
      .expectOne((r) => r.url === '/api/v1/invoices' && r.params.get('limit') === '50')
      .flush([INVOICE]);
    backend.expectOne('/api/v1/invoices/spend/monthly').flush([
      {
        key: '2026-10',
        currency: 'EUR',
        invoices: 1,
        totalNet: 450,
        totalVat: 99,
        totalGross: 549,
      },
      {
        key: '2026-11',
        currency: 'EUR',
        invoices: 1,
        totalNet: 850,
        totalVat: 178,
        totalGross: 1028,
      },
    ]);
    await fixture.whenStable();

    expect(el.querySelector('tbody tr')?.textContent).toContain('Studio Rossi');
    expect(el.querySelector('tbody tr')?.textContent).toContain('€1,028.00');
    const heights = [...el.querySelectorAll<HTMLElement>('.fill')].map((f) => f.style.height);
    expect(heights.map((h) => Math.round(parseFloat(h)))).toEqual([53, 100]);

    (el.querySelector('tbody tr') as HTMLElement).click();
    TestBed.tick();
    backend.expectOne('/api/v1/invoices/doc-1/findings').flush([
      {
        documentId: 'doc-1',
        ruleId: 'VAT_RATE',
        severity: 'WARN',
        field: 'rate',
        explanation: 'Unusual rate',
      },
    ]);
    await fixture.whenStable();
    expect(el.querySelector('.findings')?.textContent).toContain('Unusual rate');
    expect(el.querySelector('.findings .badge')?.classList).toContain('warn');

    fixture.componentInstance.supplier.set('Rossi');
    TestBed.tick();
    backend
      .expectOne((r) => r.url === '/api/v1/invoices' && r.params.get('supplier') === 'Rossi')
      .flush([]);
    await fixture.whenStable();
    expect(el.textContent).toContain('No invoices yet');
  });
});
