import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  InjectionToken,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { switchMap, takeWhile, timer } from 'rxjs';
import { DocumentStatus } from '../../core/api/api.models';
import { DocumentsApi } from '../../core/api/documents.api';
import { errorMessage } from '../../core/api/http';
import { TranslatePipe } from '../../core/i18n/translate.pipe';

/** How often a document's status is polled until it is INDEXED or FAILED. */
export const STATUS_POLL_MS = new InjectionToken<number>('STATUS_POLL_MS', {
  factory: () => 2000,
});

export type UploadStatus = DocumentStatus | 'UPLOADING';

export interface UploadItem {
  localId: number;
  fileName: string;
  sizeBytes: number;
  status: UploadStatus;
  documentId?: string;
  duplicate?: boolean;
  error?: string;
}

const PIPELINE: DocumentStatus[] = ['RECEIVED', 'VALIDATED', 'EXTRACTED', 'INDEXED'];
const DONE: UploadStatus[] = ['INDEXED', 'FAILED'];

@Component({
  selector: 'app-upload-page',
  imports: [TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './upload.page.html',
  styleUrl: './upload.page.scss',
})
export class UploadPage {
  private readonly api = inject(DocumentsApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly pollMs = inject(STATUS_POLL_MS);
  private nextId = 1;

  protected readonly uploads = signal<UploadItem[]>([]);
  protected readonly dragging = signal(false);
  protected readonly pipeline = PIPELINE;
  protected readonly accept = '.xml,application/xml,text/xml,application/pdf,image/jpeg,image/png';

  onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    this.uploadAll(event.dataTransfer?.files);
  }

  onPick(input: HTMLInputElement): void {
    this.uploadAll(input.files);
    input.value = '';
  }

  /** Index of the pipeline step reached, for the progress dots (-1 while uploading). */
  protected step(status: UploadStatus): number {
    return PIPELINE.indexOf(status as DocumentStatus);
  }

  protected badge(status: UploadStatus): string {
    return status === 'INDEXED' ? 'ok' : status === 'FAILED' ? 'err' : 'warn';
  }

  protected size(bytes: number): string {
    return bytes < 1024 ? `${bytes} B` : `${Math.round(bytes / 1024)} KB`;
  }

  uploadAll(files: FileList | File[] | null | undefined): void {
    for (const file of Array.from(files ?? [])) {
      this.upload(file);
    }
  }

  private upload(file: File): void {
    const localId = this.nextId++;
    this.uploads.update((items) => [
      { localId, fileName: file.name, sizeBytes: file.size, status: 'UPLOADING' },
      ...items,
    ]);
    this.api
      .upload(file)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => {
          this.patch(localId, {
            documentId: res.documentId,
            status: res.status,
            duplicate: res.duplicate,
          });
          this.poll(localId, res.documentId);
        },
        error: (err: unknown) =>
          this.patch(localId, { status: 'FAILED', error: errorMessage(err) }),
      });
  }

  private poll(localId: number, documentId: string): void {
    timer(this.pollMs, this.pollMs)
      .pipe(
        switchMap(() => this.api.get(documentId)),
        takeWhile((doc) => !DONE.includes(doc.status), true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (doc) => this.patch(localId, { status: doc.status }),
        error: (err: unknown) => this.patch(localId, { error: errorMessage(err) }),
      });
  }

  private patch(localId: number, change: Partial<UploadItem>): void {
    this.uploads.update((items) =>
      items.map((item) => (item.localId === localId ? { ...item, ...change } : item)),
    );
  }
}
