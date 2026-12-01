import { Routes } from '@angular/router';

/** Feature pages are lazy-loaded standalone components. */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'documents' },
  {
    path: 'documents',
    loadComponent: () => import('./features/upload/upload.page').then((m) => m.UploadPage),
  },
  {
    path: 'chat',
    loadComponent: () => import('./features/chat/chat.page').then((m) => m.ChatPage),
  },
  { path: '**', redirectTo: 'documents' },
];
