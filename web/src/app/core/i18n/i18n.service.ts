import { DOCUMENT } from '@angular/common';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { MessageKey, Messages, en, it } from './messages';

export type Lang = 'en' | 'it';

const STORAGE_KEY = 'auditflow.lang';
const CATALOGS: Record<Lang, Messages> = { en, it };

/**
 * Runtime EN/IT switch on a signal: every template that reads {@link t} (through the
 * {@code t} pipe) re-renders when the language changes, with no reload and no second build.
 */
@Injectable({ providedIn: 'root' })
export class I18n {
  private readonly document = inject(DOCUMENT);

  readonly lang = signal<Lang>(this.initialLang());
  /** BCP 47 locale for Intl number/date formatting. */
  readonly locale = computed(() => (this.lang() === 'it' ? 'it-IT' : 'en-GB'));

  constructor() {
    effect(() => {
      const lang = this.lang();
      this.document.documentElement.lang = lang;
      this.storage()?.setItem(STORAGE_KEY, lang);
    });
  }

  t(key: MessageKey, params?: Record<string, string | number>): string {
    const template = CATALOGS[this.lang()][key] ?? key;
    if (!params) {
      return template;
    }
    return template.replace(/\{(\w+)}/g, (match, name: string) =>
      name in params ? String(params[name]) : match,
    );
  }

  toggle(): void {
    this.lang.update((lang) => (lang === 'en' ? 'it' : 'en'));
  }

  private initialLang(): Lang {
    const stored = this.storage()?.getItem(STORAGE_KEY);
    if (stored === 'en' || stored === 'it') {
      return stored;
    }
    return this.document.defaultView?.navigator.language?.startsWith('it') ? 'it' : 'en';
  }

  private storage(): Storage | undefined {
    try {
      return this.document.defaultView?.localStorage;
    } catch {
      return undefined;
    }
  }
}
