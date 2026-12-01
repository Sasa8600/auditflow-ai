import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CORRELATION_HEADER, correlationIdInterceptor, errorMessage } from './http';

describe('http helpers', () => {
  it('adds a correlation id unless one is set', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([correlationIdInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    const http = TestBed.inject(HttpClient);
    const backend = TestBed.inject(HttpTestingController);

    http.get('/api/v1/a').subscribe();
    http.get('/api/v1/b', { headers: { [CORRELATION_HEADER]: 'fixed' } }).subscribe();

    expect(backend.expectOne('/api/v1/a').request.headers.get(CORRELATION_HEADER)).toMatch(/.{8,}/);
    expect(backend.expectOne('/api/v1/b').request.headers.get(CORRELATION_HEADER)).toBe('fixed');
  });

  it('reads problem details first', () => {
    const problem = new HttpErrorResponse({
      status: 400,
      error: { title: 'Bad', detail: 'topK too big' },
    });
    expect(errorMessage(problem)).toBe('topK too big');
    expect(errorMessage(new HttpErrorResponse({ status: 503 }))).toBe('HTTP 503');
    expect(errorMessage(new Error('boom'))).toBe('boom');
    expect(errorMessage('x')).toBe('x');
  });
});
