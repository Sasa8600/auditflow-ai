import { Pipe, PipeTransform, inject } from '@angular/core';
import { I18n } from './i18n.service';
import { MessageKey } from './messages';

/**
 * {@code {{ 'nav.chat' | t }}}. Not pure: it reads the language signal, so it must run on every
 * change detection of the view to pick up a switch (the work is a map lookup).
 */
@Pipe({ name: 't', pure: false })
export class TranslatePipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(key: MessageKey | string, params?: Record<string, string | number>): string {
    return this.i18n.t(key as MessageKey, params);
  }
}
