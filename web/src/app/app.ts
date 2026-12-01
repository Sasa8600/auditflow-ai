import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { I18n } from './core/i18n/i18n.service';
import { TranslatePipe } from './core/i18n/translate.pipe';
import { MessageKey } from './core/i18n/messages';

interface NavItem {
  path: string;
  label: MessageKey;
}

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="topbar">
      <a class="brand" routerLink="/">
        <strong>{{ 'app.title' | t }}</strong>
        <span class="muted">{{ 'app.tagline' | t }}</span>
      </a>
      <nav>
        @for (item of nav; track item.path) {
          <a [routerLink]="item.path" routerLinkActive="active">{{ item.label | t }}</a>
        }
      </nav>
      <div class="lang" role="group" [attr.aria-label]="'lang.switch' | t">
        <button type="button" [class.on]="i18n.lang() === 'en'" (click)="i18n.lang.set('en')">
          EN
        </button>
        <button type="button" [class.on]="i18n.lang() === 'it'" (click)="i18n.lang.set('it')">
          IT
        </button>
      </div>
    </header>
    <main>
      <router-outlet />
    </main>
  `,
  styleUrl: './app.scss',
})
export class App {
  protected readonly i18n = inject(I18n);
  protected readonly nav: NavItem[] = [
    { path: '/documents', label: 'nav.upload' },
    { path: '/chat', label: 'nav.chat' },
    { path: '/invoices', label: 'nav.invoices' },
    { path: '/quality', label: 'nav.quality' },
  ];
}
