import { clubNameFontSize } from '@/features/club/clubNameFontSize';

const LONG = 'Turn- und Sportverein Musterhausen';

describe('clubNameFontSize', () => {
  it('keeps the base size for a short name', () => {
    expect(clubNameFontSize('TV Alpha', 303, 17)).toBe(17);
    expect(clubNameFontSize('TV Alpha', 303, 20)).toBe(20);
  });

  it('shrinks a long name when there is little room', () => {
    const size = clubNameFontSize(LONG, 303, 17);
    expect(size).toBeLessThan(17);
    expect(size).toBeGreaterThanOrEqual(13);
  });

  it('keeps the base size for a long name when there is enough room', () => {
    expect(clubNameFontSize(LONG, 1000, 17)).toBe(17);
  });

  it('never goes below 13', () => {
    expect(clubNameFontSize(LONG.repeat(5), 303, 17)).toBe(13);
    expect(clubNameFontSize(LONG, 0, 17)).toBe(13);
  });
});
