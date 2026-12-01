import { segments } from './answer-segments';

describe('segments', () => {
  it('splits text and citation markers', () => {
    expect(segments('VAT is 178 EUR [1], total 1028 [2].')).toEqual([
      { text: 'VAT is 178 EUR ' },
      { cite: 1 },
      { text: ', total 1028 ' },
      { cite: 2 },
      { text: '.' },
    ]);
  });

  it('keeps markup as text and ignores non-numeric brackets', () => {
    expect(segments('<b>x</b> [a]')).toEqual([{ text: '<b>x</b> [a]' }]);
    expect(segments('')).toEqual([]);
  });
});
