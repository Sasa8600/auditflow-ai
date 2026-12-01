import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { I18n } from './core/i18n/i18n.service';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([])],
    }).compileComponents();
    TestBed.inject(I18n).lang.set('en');
  });

  it('renders the shell and switches the language from the header', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.brand')?.textContent).toContain('Invoice audit copilot');

    const it = [...el.querySelectorAll<HTMLButtonElement>('.lang button')].find(
      (b) => b.textContent?.trim() === 'IT',
    )!;
    it.click();
    await fixture.whenStable();
    expect(el.querySelector('.brand')?.textContent).toContain('Copilota');
    expect(it.classList).toContain('on');
  });
});
