import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { I18n } from '../../core/i18n/i18n.service';
import { STATUS_POLL_MS, UploadPage } from './upload.page';

describe('UploadPage', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      imports: [UploadPage],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: STATUS_POLL_MS, useValue: 1000 },
      ],
    });
    TestBed.inject(I18n).lang.set('en');
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
    vi.useRealTimers();
  });

  function statuses(el: HTMLElement): string[] {
    return [...el.querySelectorAll('[data-testid=status]')].map((s) => s.textContent!.trim());
  }

  it('uploads, then polls the status until the document is indexed', () => {
    const fixture = TestBed.createComponent(UploadPage);
    const page = fixture.componentInstance;
    const el = fixture.nativeElement as HTMLElement;

    page.uploadAll([new File(['<xml/>'], 'IT01234567897_FPR01.xml', { type: 'application/xml' })]);
    fixture.detectChanges();
    expect(statuses(el)).toEqual(['Uploading']);

    const upload = backend.expectOne('/api/v1/documents');
    expect(upload.request.body).toBeInstanceOf(FormData);
    upload.flush({ documentId: 'doc-1', status: 'RECEIVED', duplicate: true });
    fixture.detectChanges();
    expect(statuses(el)).toEqual(['Received']);
    expect(el.textContent).toContain('already uploaded');

    vi.advanceTimersByTime(1000);
    backend
      .expectOne('/api/v1/documents/doc-1')
      .flush({ documentId: 'doc-1', status: 'EXTRACTED' });
    fixture.detectChanges();
    expect(statuses(el)).toEqual(['Extracted']);
    expect(el.querySelectorAll('.dot.done').length).toBe(3);

    vi.advanceTimersByTime(1000);
    backend.expectOne('/api/v1/documents/doc-1').flush({ documentId: 'doc-1', status: 'INDEXED' });
    fixture.detectChanges();
    expect(statuses(el)).toEqual(['Ready']);

    vi.advanceTimersByTime(5000);
    backend.expectNone('/api/v1/documents/doc-1');
  });

  it('shows the server message when the upload is rejected', () => {
    const fixture = TestBed.createComponent(UploadPage);
    fixture.componentInstance.uploadAll([new File(['x'], 'notes.txt')]);
    backend
      .expectOne('/api/v1/documents')
      .flush({ detail: 'Unsupported content type' }, { status: 415, statusText: 'Unsupported' });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(statuses(el)).toEqual(['Failed']);
    expect(el.querySelector('.error')?.textContent).toContain('Unsupported content type');
  });
});
