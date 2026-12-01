import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { DocumentResponse, UploadResponse } from './api.models';

@Injectable({ providedIn: 'root' })
export class DocumentsApi {
  private readonly http = inject(HttpClient);

  /** {@code 202 Accepted}; the same file twice returns the same id with {@code duplicate: true}. */
  upload(file: File): Observable<UploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<UploadResponse>('/api/v1/documents', form);
  }

  get(id: string): Observable<DocumentResponse> {
    return this.http.get<DocumentResponse>(`/api/v1/documents/${encodeURIComponent(id)}`);
  }
}
