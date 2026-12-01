import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { EvalRun } from './api.models';

@Injectable({ providedIn: 'root' })
export class QualityApi {
  private readonly http = inject(HttpClient);

  /** Synchronous on the server: minutes on a local model. */
  runEvals(judge: boolean): Observable<EvalRun> {
    return this.http.post<EvalRun>('/api/v1/evals/run', null, { params: { judge } });
  }
}
